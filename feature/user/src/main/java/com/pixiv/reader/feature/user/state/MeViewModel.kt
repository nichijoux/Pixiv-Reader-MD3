package com.pixiv.reader.feature.user.state

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.feature.user.data.AndroidStorage
import com.pixiv.reader.shared.design.androidResourceId
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.network.model.PIXIV_MESSAGES_URL
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.datastore.DeviceSettings
import com.pixiv.reader.core.network.fanbox.FanboxRepository
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.SessionRepository
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.network.update.AppUpdateChecker
import com.pixiv.reader.core.network.update.AppUpdateDownloader
import com.pixiv.reader.core.network.update.AppUpdateVersion
import com.pixiv.reader.core.network.update.UpdateDownloadState
import com.pixiv.reader.core.network.update.UpdateRateLimitedException
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.LocalDataBackupManager
import com.pixiv.reader.feature.user.data.storageSize
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MeViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val sessionRepository: SessionRepository,
    private val repository: PixivRepository,
    private val userPreferences: UserPreferences,
    private val updateChecker: AppUpdateChecker,
    private val updateDownloader: AppUpdateDownloader,
    storageStore: AndroidStorage,
    private val fanboxRepository: FanboxRepository,
    private val localDataBackupManager: LocalDataBackupManager,
    private val localActions: LocalActions,
    textTranslator: TextTranslator,
) : MessageViewModel() {

    private val appContext: Context = context.applicationContext

    val user = sessionRepository.currentUser?.user
    val otherAccounts = sessionRepository.otherAccounts()
    fun switchAccount(uid: Long) = sessionRepository.switchAccount(uid)

    internal val drafts = SettingsDrafts()
    val networkSettings get() = repository.settings.form()
    fun saveNetwork(form: NetworkForm) = repository.applyNetwork(NetworkSettings(form))
    val translations = textTranslator.client
    val settings = userPreferences.deviceSettings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), DeviceSettings(),
    )

    val editor = SettingsEditor(libraryEdits.launch) { changes ->
        userPreferences.saveSettings(changes)
        if (changes.imageCacheLimit != null) {
            sendMessage(UiMessage(R.string.me_cache_limit_restart_hint, type = MessageType.INFO))
        }
    }

    fun setAppLockEnabled(value: Boolean) = libraryEdits.launch { userPreferences.setAppLockEnabled(value) }
    fun setPrivacyScreenEnabled(value: Boolean) = libraryEdits.launch { userPreferences.setPrivacyScreenEnabled(value) }
    fun setNovelExportDir(uri: String) = libraryEdits.launch { userPreferences.setNovelExportDir(uri) }

    /**
     * 存在 ≠ 有效：cookie 过期后原生首页按 401 引导重登（FanboxViewModel）。
     */
    fun hasFanboxSession(): Boolean = fanboxRepository.hasSession()

    /**
     * 首次点击（本会话未完成浏览器 SSO）先开系统浏览器走 pixiv 授权：登录完成 302 到 `pixiv://account/login`
     * 唤起本 app，浏览器同时拿到网页登录态，再次点击同一入口才能直达目标页。
     */
    fun openTalk() {
        if (sessionRepository.webSsoCompleted) {
            openBrowser(PIXIV_MESSAGES_URL)
            return
        }
        viewModelScope.launch {
            sendMessage(UiMessage(R.string.me_web_sso_hint))
            if (!openBrowser(sessionRepository.webLoginUrl())) sessionRepository.cancelLogin()
        }
    }

    private fun openBrowser(url: String): Boolean {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { appContext.startActivity(intent) }
            .onFailure {
                viewModelScope.launch {
                    sendMessage(UiMessage(R.string.me_web_open_failed))
                }
            }.isSuccess
    }

    val versionName: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    internal val changelog: StateFlow<OfflineChangelog?> = flow {
        emit(OfflineChangelog(appContext.assets::open))
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Lazily, null)

    suspend fun fetchHistory(release: AppRelease, currentVersion: String) =
        updateChecker.fetchHistory(release, currentVersion)

    private val _updateDialog = MutableStateFlow<AppRelease?>(null)
    val updateDialog: StateFlow<AppRelease?> = _updateDialog.asStateFlow()

    val storage = StorageSession(
        storageStore, libraryEdits,
        failure = { sendMessage(UiMessage(it.androidResourceId(), type = MessageType.ERROR)) },
        cleaned = { confirmed, bytes ->
            if (confirmed == null) {
                sendMessage(UiMessage(R.string.me_cache_cleared, type = MessageType.SUCCESS))
            } else {
                val message = if (bytes == confirmed.reclaimable) R.string.storage_cleaned else R.string.storage_skipped
                sendMessage(UiMessage(message, listOf(storageSize(bytes))))
            }
        },
    )

    fun notifyAutoWallpaperTriggered() {
        viewModelScope.launch {
            sendMessage(UiMessage(R.string.me_auto_wallpaper_triggered, type = MessageType.INFO))
        }
    }

    /** 启动自动检查（已最新/失败均静默）与手动点击（三态全反馈）走不同提示分支，按当前更新通道检查。 */
    fun checkUpdate(auto: Boolean = false) {
        viewModelScope.launch {
            val channel = userPreferences.updateChannel.first()
            updateChecker.latestRelease(channel)
                .onSuccess { release ->
                    // 404（仓库尚无发布）与「已最新」同路径提示
                    if (release != null && AppUpdateVersion.isNewer(versionName, release.tagName)) {
                        _updateDialog.value = release
                    } else if (!auto) {
                        sendMessage(
                            UiMessage(
                                res = if (channel == com.pixiv.reader.core.common.config.UpdateChannel.PRERELEASE) {
                                    R.string.me_already_latest_prerelease
                                } else {
                                    R.string.me_already_latest
                                },
                                type = MessageType.INFO,
                            ),
                        )
                    }
                }
                .onFailure { error ->
                    if (!auto) {
                        val message = when (error) {
                            is UpdateRateLimitedException -> {
                                val nowSec = System.currentTimeMillis() / 1000L
                                val waitMinutes = error.resetEpochSeconds
                                    ?.let { reset -> ((reset - nowSec + 59L) / 60L).takeIf { it > 0L } }
                                if (waitMinutes != null) {
                                    UiMessage(
                                        R.string.me_update_rate_limited_minutes,
                                        listOf(waitMinutes),
                                        type = MessageType.ERROR,
                                    )
                                } else {
                                    UiMessage(
                                        R.string.me_update_rate_limited,
                                        type = MessageType.ERROR,
                                    )
                                }
                            }
                            else -> UiMessage(
                                R.string.me_update_check_failed,
                                listOf(error.message ?: ""),
                                type = MessageType.ERROR,
                            )
                        }
                        sendMessage(message)
                    }
                }
        }
    }

    val updateDownloadState: StateFlow<UpdateDownloadState> = updateDownloader.state

    fun startUpdateDownload(release: AppRelease): Boolean = updateDownloader.startDownload(release)

    fun cancelUpdateDownload() {
        updateDownloader.cancel()
    }

    fun dismissUpdateDialog() {
        _updateDialog.value = null
    }

    fun exportBackup(uri: Uri) = backup(uri, importing = false)
    fun importBackup(uri: Uri) = backup(uri, importing = true)

    private fun backup(uri: Uri, importing: Boolean) = storage.backup {
        try {
            val summary = if (importing) {
                localActions.restoreBackup { localDataBackupManager.importFromUri(uri).getOrThrow() }
                    .also { storage.refresh() }
            } else localDataBackupManager.exportToUri(uri, versionName).getOrThrow()
            val message = if (importing) R.string.me_backup_import_success else R.string.me_backup_export_success
            sendMessage(UiMessage(message, listOf(summary.totalRecords), MessageType.SUCCESS))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = if (importing) R.string.me_backup_import_failed else R.string.me_backup_export_failed
            sendMessage(UiMessage(message, listOf(e.message.orEmpty()), MessageType.ERROR))
        }
    }
}
