package com.pixiv.reader.feature.user.state

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.config.NovelDefaultTab
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.common.config.WidgetSource
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.DownloadStorage
import com.pixiv.reader.core.download.DownloadUsage
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.core.network.fanbox.FanboxRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.session.SessionRepository
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.core.network.translate.LlmPreset
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.TranslationTestResult
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.network.update.AppUpdateChecker
import com.pixiv.reader.core.network.update.AppUpdateDownloader
import com.pixiv.reader.core.network.update.AppUpdateVersion
import com.pixiv.reader.core.network.update.ReleaseHistory
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.network.update.UpdateDownloadState
import com.pixiv.reader.core.network.update.UpdateRateLimitedException
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.LocalDataBackupManager
import com.pixiv.reader.feature.user.data.StorageUsage
import com.pixiv.reader.feature.user.data.cacheBytes
import com.pixiv.reader.feature.user.data.clearCacheFiles
import com.pixiv.reader.feature.user.data.measureStorage
import com.pixiv.reader.feature.user.data.storageSize
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class MeViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val sessionRepository: SessionRepository,
    private val repository: PixivRepository,
    private val userPreferences: UserPreferences,
    private val updateChecker: AppUpdateChecker,
    private val updateDownloader: AppUpdateDownloader,
    private val feedSnapshotStore: FeedSnapshotStore,
    private val readingProgressDao: ReadingProgressDao,
    private val fanboxRepository: FanboxRepository,
    private val localDataBackupManager: LocalDataBackupManager,
    private val downloadStorage: DownloadStorage,
    private val textTranslator: TextTranslator,
) : MessageViewModel() {

    private val appContext: Context = context.applicationContext

    private val _user = MutableStateFlow<User?>(sessionRepository.currentUser?.user)
    val user: StateFlow<User?> = _user.asStateFlow()

    val ownUid: Long? get() = _user.value?.id
    val otherAccounts = sessionRepository.otherAccounts()
    fun switchAccount(uid: Long) = sessionRepository.switchAccount(uid)

    // 草稿随设置页的返回栈项保留，切换分类、打开子页或切换语言不丢失，也不把密钥写进 SavedState。
    private val _networkDraft = MutableStateFlow<NetworkSettings?>(null)
    internal val networkDraft = _networkDraft.asStateFlow()
    val networkSettings get() = repository.settings
    internal fun editNetwork(value: NetworkSettings) {
        _networkDraft.value = value.takeUnless { it == networkSettings }
    }
    fun saveNetwork(settings: NetworkSettings) {
        repository.applyNetwork(settings)
        _networkDraft.value = null
    }

    private val _translationDraft = MutableStateFlow<TranslationSettings?>(null)
    internal val translationDraft = _translationDraft.asStateFlow()
    val translationSettings: StateFlow<TranslationSettings> = textTranslator.settings
    internal fun editTranslation(value: TranslationSettings) {
        _translationDraft.value = value.takeUnless { it == translationSettings.value.copy(llmPresets = emptyList()) }
    }
    fun saveTranslationSettings(settings: TranslationSettings) {
        textTranslator.applySettings(settings)
        _translationDraft.value = null
    }
    fun saveLlmPreset(preset: LlmPreset) = textTranslator.saveLlmPreset(preset)
    fun deleteLlmPreset(name: String) = textTranslator.deleteLlmPreset(name)
    suspend fun fetchLlmModels(baseUrl: String, apiKey: String): Result<List<String>> =
        textTranslator.fetchLlmModels(baseUrl, apiKey)
    suspend fun testTranslation(draft: TranslationSettings, sampleText: String): TranslationTestResult =
        textTranslator.testTranslation(draft, sampleText)

    /**
     * 存在 ≠ 有效：cookie 过期后原生首页按 401 引导重登（FanboxHomeViewModel）。
     */
    fun hasFanboxSession(): Boolean = fanboxRepository.hasSession()

    /**
     * 首次点击（本会话未完成浏览器 SSO）先开系统浏览器走 pixiv 授权：登录完成 302 到 `pixiv://account/login`
     * 唤起本 app，浏览器同时拿到网页登录态，再次点击同一入口才能直达目标页。
     */
    fun openEcosystemPage(targetUrl: String) {
        if (sessionRepository.webSsoCompleted) {
            openBrowser(targetUrl)
            return
        }
        viewModelScope.launch {
            sendMessage(UiMessage(R.string.me_web_sso_hint))
            openBrowser(sessionRepository.webLoginUrl())
        }
    }

    private fun openBrowser(url: String) {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
            .onFailure { e ->
                viewModelScope.launch {
                    sendMessage(UiMessage(R.string.me_web_open_failed, listOf(e.message ?: "")))
                }
            }
    }

    val versionName: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    internal val changelog: StateFlow<OfflineChangelog?> = flow {
        emit(OfflineChangelog { name ->
            appContext.assets.open(name).bufferedReader().use { it.readText() }
        })
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Lazily, null)

    suspend fun fetchHistory(release: AppRelease, currentVersion: String) =
        updateChecker.fetchHistory(release, currentVersion)

    private val _updateDialog = MutableStateFlow<AppRelease?>(null)
    val updateDialog: StateFlow<AppRelease?> = _updateDialog.asStateFlow()

    private fun <T> Flow<T>.asPrefState(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private fun launchPref(block: suspend UserPreferences.() -> Unit) {
        viewModelScope.launch { userPreferences.block() }
    }

    private fun launchPrefSafe(block: suspend UserPreferences.() -> Unit) {
        viewModelScope.launch { runCatching { userPreferences.block() } }
    }

    val themeMode: StateFlow<ThemeMode> = userPreferences.themeMode.asPrefState(ThemeMode.FOLLOW_SYSTEM)
    val dynamicColor: StateFlow<Boolean> = userPreferences.dynamicColor.asPrefState(true)
    val colorStyleEnabled: StateFlow<Boolean> = userPreferences.colorStyleEnabled.asPrefState(false)
    val bottomNavBarStyle: StateFlow<BottomNavBarStyle> = userPreferences.bottomNavBarStyle.asPrefState(BottomNavBarStyle.DOCKED)
    val appFontScale: StateFlow<Float> = userPreferences.appFontScale.asPrefState(1f)
    val appFontFollowsSystem: StateFlow<Boolean> = userPreferences.appFontFollowsSystem.asPrefState(true)
    val appLanguage: StateFlow<String> = userPreferences.appLanguage.asPrefState("system")
    val autoUpdate: StateFlow<Boolean> = userPreferences.autoUpdate.asPrefState(true)
    val updateChannel: StateFlow<com.pixiv.reader.core.common.config.UpdateChannel> =
        userPreferences.updateChannel.asPrefState(com.pixiv.reader.core.common.config.UpdateChannel.STABLE)
    val novelDefaultTab: StateFlow<NovelDefaultTab> = userPreferences.novelDefaultTab.asPrefState(NovelDefaultTab.RECOMMEND)
    val novelDefaultLanguage: StateFlow<NovelLanguageFilter> = userPreferences.novelDefaultLanguage.asPrefState(NovelLanguageFilter.ALL)
    val viewerOrientation: StateFlow<ViewerOrientation> = userPreferences.viewerOrientation.asPrefState(ViewerOrientation.HORIZONTAL)
    val viewerVolumeKeyPaging: StateFlow<Boolean> = userPreferences.viewerVolumeKeyPaging.asPrefState(false)
    val viewerTapPaging: StateFlow<Boolean> = userPreferences.viewerTapPaging.asPrefState(false)
    val followSortMode: StateFlow<FollowSortMode> = userPreferences.followSortMode.asPrefState(FollowSortMode.FOLLOW_TIME)
    val novelExportDir: StateFlow<String> = userPreferences.novelExportDir.asPrefState("")
    /** 占位符 {title}/{author}/{id}/{series}，缺失项渲染为空。 */
    val novelFileNameTemplate: StateFlow<String> = userPreferences.novelFileNameTemplate.asPrefState(NovelFileNameTemplate.DEFAULT_SINGLE)
    val novelFileNameTemplateSeries: StateFlow<String> = userPreferences.novelFileNameTemplateSeries.asPrefState(NovelFileNameTemplate.DEFAULT_SERIES)
    /** 打开 App / 回前台时检测剪贴板并提示跳转。 */
    val clipboardLinkPrompt: StateFlow<Boolean> = userPreferences.clipboardLinkPrompt.asPrefState(true)
    val hideR18: StateFlow<Boolean> = userPreferences.hideR18.asPrefState(false)
    val hideAi: StateFlow<Boolean> = userPreferences.hideAi.asPrefState(false)
    val defaultBookmarkPrivate: StateFlow<Boolean> = userPreferences.defaultBookmarkPrivate.asPrefState(false)
    val doubleTapBookmark: StateFlow<Boolean> = userPreferences.doubleTapBookmark.asPrefState(true)
    val appLockEnabled: StateFlow<Boolean> = userPreferences.appLockEnabled.asPrefState(false)
    val privacyScreenEnabled: StateFlow<Boolean> = userPreferences.privacyScreenEnabled.asPrefState(false)
    val illustFolderByAuthor: StateFlow<Boolean> = userPreferences.illustFolderByAuthor.asPrefState(false)
    val illustFileNameTemplate: StateFlow<String> = userPreferences.illustFileNameTemplate.asPrefState(IllustFileNameTemplate.DEFAULT)
    val waterfallColumnsPortrait: StateFlow<Int> = userPreferences.waterfallColumnsPortrait.asPrefState(0)
    val waterfallColumnsLandscape: StateFlow<Int> = userPreferences.waterfallColumnsLandscape.asPrefState(0)
    val illustCompactCard: StateFlow<Boolean> = userPreferences.illustCompactCard.asPrefState(false)
    val thumbImageQuality: StateFlow<ThumbImageQuality> = userPreferences.thumbImageQuality.asPrefState(ThumbImageQuality.MEDIUM)
    val detailImageQuality: StateFlow<DetailImageQuality> = userPreferences.detailImageQuality.asPrefState(DetailImageQuality.LARGE)
    val imageCacheLimit: StateFlow<ImageCacheLimit> = userPreferences.imageCacheLimit.asPrefState(ImageCacheLimit.MB_256)
    val widgetSource: StateFlow<WidgetSource> = userPreferences.widgetSource.asPrefState(WidgetSource.DAILY_RANKING)
    val widgetShowInfo: StateFlow<Boolean> = userPreferences.widgetShowInfo.asPrefState(true)
    val autoWallpaperEnabled: StateFlow<Boolean> = userPreferences.autoWallpaperEnabled.asPrefState(false)
    val autoWallpaperSource: StateFlow<AutoWallpaperSource> = userPreferences.autoWallpaperSource.asPrefState(AutoWallpaperSource.DAILY_RANKING)
    val autoWallpaperTarget: StateFlow<AutoWallpaperTarget> = userPreferences.autoWallpaperTarget.asPrefState(AutoWallpaperTarget.BOTH)
    val autoWallpaperInterval: StateFlow<AutoWallpaperInterval> = userPreferences.autoWallpaperInterval.asPrefState(AutoWallpaperInterval.HOURS_24)
    val autoWallpaperWifiOnly: StateFlow<Boolean> = userPreferences.autoWallpaperWifiOnly.asPrefState(true)

    private val _cacheSize = MutableStateFlow(context.getString(R.string.me_cache_calculating))
    val cacheSize: StateFlow<String> = _cacheSize.asStateFlow()

    private val _storage = MutableStateFlow<LoadState<StorageUsage>>(LoadState.Loading)
    internal val storage = _storage.asStateFlow()
    private val _storageRefreshing = MutableStateFlow(false)
    val storageRefreshing: StateFlow<Boolean> = _storageRefreshing.asStateFlow()
    private var storageJob: Job? = null
    private var downloadsSnapshot: DownloadUsage? = null

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    fun setThemeMode(value: ThemeMode) = launchPref { setThemeMode(value) }
    fun setDynamicColor(value: Boolean) = launchPref { setDynamicColor(value) }
    /** MainActivity 经 CompositionLocal 下发，落盘后全局即时生效。 */
    fun setColorStyleEnabled(value: Boolean) = launchPref { setColorStyleEnabled(value) }
    fun setBottomNavBarStyle(value: BottomNavBarStyle) = launchPref { setBottomNavBarStyle(value) }
    fun setAppFontScale(value: Float) = launchPref { setAppFontScale(value) }
    fun setAppFontFollowsSystem(value: Boolean) = launchPref { setAppFontFollowsSystem(value) }

    /** 落盘结束后回调写入是否成功（取消则正常向上传播，不回调）。 */
    fun setAppLanguage(value: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val success = try {
                userPreferences.setAppLanguage(value)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            onDone(success)
        }
    }

    fun setAutoUpdate(value: Boolean) = launchPref { setAutoUpdate(value) }
    fun setAppLockEnabled(value: Boolean) = launchPref { setAppLockEnabled(value) }
    fun setPrivacyScreenEnabled(value: Boolean) = launchPref { setPrivacyScreenEnabled(value) }
    /** 空串 = 恢复默认应用私有目录。 */
    fun setNovelExportDir(uri: String) = launchPrefSafe { setNovelExportDir(uri) }
    fun resetNovelExportDir() = launchPrefSafe { setNovelExportDir("") }
    fun setNovelFileNameTemplates(single: String, series: String) = launchPrefSafe {
        setNovelFileNameTemplate(single)
        setNovelFileNameTemplateSeries(series)
    }
    fun resetNovelFileNameTemplates() = launchPrefSafe {
        setNovelFileNameTemplate(NovelFileNameTemplate.DEFAULT_SINGLE)
        setNovelFileNameTemplateSeries(NovelFileNameTemplate.DEFAULT_SERIES)
    }
    fun setNovelDefaultTab(value: NovelDefaultTab) = launchPref { setNovelDefaultTab(value) }
    fun setNovelDefaultLanguage(value: NovelLanguageFilter) = launchPref { setNovelDefaultLanguage(value) }
    fun setClipboardLinkPrompt(value: Boolean) = launchPrefSafe { setClipboardLinkPrompt(value) }
    fun setHideR18(value: Boolean) = launchPrefSafe { setHideR18(value) }
    fun setHideAi(value: Boolean) = launchPrefSafe { setHideAi(value) }
    fun setDefaultBookmarkPrivate(value: Boolean) = launchPrefSafe { setDefaultBookmarkPrivate(value) }
    fun setDoubleTapBookmark(value: Boolean) = launchPrefSafe { setDoubleTapBookmark(value) }
    fun setIllustFolderByAuthor(value: Boolean) = launchPrefSafe { setIllustFolderByAuthor(value) }
    fun setIllustFileNameTemplate(template: String) = launchPrefSafe { setIllustFileNameTemplate(template) }
    fun resetIllustFileNameTemplate() = launchPrefSafe { setIllustFileNameTemplate(IllustFileNameTemplate.DEFAULT) }
    fun setWaterfallColumnsPortrait(value: Int) = launchPrefSafe { setWaterfallColumnsPortrait(value) }
    fun setWaterfallColumnsLandscape(value: Int) = launchPrefSafe { setWaterfallColumnsLandscape(value) }
    fun setIllustCompactCard(value: Boolean) = launchPrefSafe { setIllustCompactCard(value) }
    fun setThumbImageQuality(value: ThumbImageQuality) = launchPrefSafe { setThumbImageQuality(value) }
    fun setDetailImageQuality(value: DetailImageQuality) = launchPrefSafe { setDetailImageQuality(value) }
    fun setWidgetSource(value: WidgetSource) = launchPrefSafe { setWidgetSource(value) }
    fun setWidgetShowInfo(value: Boolean) = launchPrefSafe { setWidgetShowInfo(value) }
    fun setAutoWallpaperEnabled(value: Boolean) = launchPrefSafe { setAutoWallpaperEnabled(value) }
    fun setAutoWallpaperSource(value: AutoWallpaperSource) = launchPrefSafe { setAutoWallpaperSource(value) }
    fun setAutoWallpaperTarget(value: AutoWallpaperTarget) = launchPrefSafe { setAutoWallpaperTarget(value) }
    fun setAutoWallpaperInterval(value: AutoWallpaperInterval) = launchPrefSafe { setAutoWallpaperInterval(value) }
    fun setAutoWallpaperWifiOnly(value: Boolean) = launchPrefSafe { setAutoWallpaperWifiOnly(value) }
    fun notifyAutoWallpaperTriggered() {
        viewModelScope.launch {
            sendMessage(UiMessage(R.string.me_auto_wallpaper_triggered, type = com.pixiv.reader.core.common.MessageType.INFO))
        }
    }
    fun setImageCacheLimit(value: ImageCacheLimit) {
        viewModelScope.launch {
            runCatching { userPreferences.setImageCacheLimit(value) }
            sendMessage(UiMessage(R.string.me_cache_limit_restart_hint, type = com.pixiv.reader.core.common.MessageType.INFO))
        }
    }
    fun setViewerOrientation(value: ViewerOrientation) = launchPref { setViewerOrientation(value) }
    fun setViewerVolumeKeyPaging(value: Boolean) = launchPrefSafe { setViewerVolumeKeyPaging(value) }
    fun setViewerTapPaging(value: Boolean) = launchPrefSafe { setViewerTapPaging(value) }
    fun setFollowSortMode(value: FollowSortMode) = launchPref { setFollowSortMode(value) }
    fun setUpdateChannel(value: com.pixiv.reader.core.common.config.UpdateChannel) =
        launchPref { setUpdateChannel(value) }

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
                                type = com.pixiv.reader.core.common.MessageType.INFO,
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
                                        type = com.pixiv.reader.core.common.MessageType.ERROR,
                                    )
                                } else {
                                    UiMessage(
                                        R.string.me_update_rate_limited,
                                        type = com.pixiv.reader.core.common.MessageType.ERROR,
                                    )
                                }
                            }
                            else -> UiMessage(
                                R.string.me_update_check_failed,
                                listOf(error.message ?: ""),
                                type = com.pixiv.reader.core.common.MessageType.ERROR,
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

    fun refreshCacheSize() {
        viewModelScope.launch { readCacheSize() }
    }

    private suspend fun readCacheSize() {
        val bytes = withContext(Dispatchers.IO) { cacheBytes(appContext.cacheDir) }
        _cacheSize.value = storageSize(bytes)
    }

    fun refreshStorage() = updateStorage()

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearCache() = updateStorage {
        withContext(Dispatchers.IO) {
            appContext.imageLoader.diskCache?.clear()
            appContext.imageLoader.memoryCache?.clear()
            clearCacheFiles(appContext.cacheDir)
        }
        feedSnapshotStore.clearAll()
        sendMessage(UiMessage(R.string.me_cache_cleared, type = com.pixiv.reader.core.common.MessageType.SUCCESS))
    }

    internal fun clearUnused(confirmed: StorageUsage) {
        val snapshot = downloadsSnapshot ?: return
        if ((_storage.value as? LoadState.Content)?.data !== confirmed || snapshot.reclaimable == 0L) return
        updateStorage {
            val removed = downloadStorage.clean(snapshot)
            val message = if (removed == snapshot.reclaimable) R.string.storage_cleaned else R.string.storage_skipped
            sendMessage(UiMessage(message, listOf(storageSize(removed))))
        }
    }

    private fun updateStorage(action: (suspend () -> Unit)? = null) {
        if (storageJob?.isActive == true) return
        val hasContent = _storage.value is LoadState.Content
        if (!hasContent) {
            _storage.value = LoadState.Loading
        }
        _storageRefreshing.value = true
        downloadsSnapshot = null
        storageJob = viewModelScope.launch {
            try {
                try {
                    action?.invoke()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    sendMessage(UiMessage(R.string.storage_clean_failed, type = com.pixiv.reader.core.common.MessageType.ERROR))
                }
                val snapshot = downloadStorage.scan()
                val usage = withContext(Dispatchers.IO) {
                    measureStorage(appContext.dataDir, snapshot, appContext.cacheDir)
                }
                _cacheSize.value = storageSize(usage.cache)
                downloadsSnapshot = snapshot
                _storage.value = LoadState.Content(usage)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (hasContent) {
                    sendMessage(UiMessage(R.string.storage_scan_failed, type = com.pixiv.reader.core.common.MessageType.ERROR))
                } else {
                    _storage.value = LoadState.Error()
                }
            } finally {
                _storageRefreshing.value = false
            }
        }
    }

    fun exportBackup(uri: Uri) {
        if (_backupBusy.value) return
        viewModelScope.launch {
            _backupBusy.value = true
            try {
                localDataBackupManager.exportToUri(uri, versionName)
                    .onSuccess { summary ->
                        sendMessage(
                            UiMessage(
                                R.string.me_backup_export_success,
                                listOf(summary.totalRecords),
                                type = com.pixiv.reader.core.common.MessageType.SUCCESS,
                            ),
                        )
                    }
                    .onFailure { e ->
                        if (e is CancellationException) throw e
                        sendMessage(
                            UiMessage(
                                R.string.me_backup_export_failed,
                                listOf(e.message.orEmpty()),
                                type = com.pixiv.reader.core.common.MessageType.ERROR,
                            ),
                        )
                    }
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun importBackup(uri: Uri) {
        if (_backupBusy.value) return
        viewModelScope.launch {
            _backupBusy.value = true
            try {
                localDataBackupManager.importFromUri(uri)
                    .onSuccess { summary ->
                        sendMessage(
                            UiMessage(
                                R.string.me_backup_import_success,
                                listOf(summary.totalRecords),
                                type = com.pixiv.reader.core.common.MessageType.SUCCESS,
                            ),
                        )
                    }
                    .onFailure { e ->
                        if (e is CancellationException) throw e
                        sendMessage(
                            UiMessage(
                                R.string.me_backup_import_failed,
                                listOf(e.message.orEmpty()),
                                type = com.pixiv.reader.core.common.MessageType.ERROR,
                            ),
                        )
                    }
            } finally {
                _backupBusy.value = false
            }
        }
    }
}

internal class OfflineChangelog(readAsset: (String) -> String) {
    val entries: List<ReleaseNote>
    val fallback: String

    init {
        fun read(name: String) = try {
            readAsset(name)
        } catch (_: IOException) {
            ""
        }
        entries = ReleaseHistory.parse(read("history.json"))
        fallback = if (entries.isEmpty()) read("CHANGELOG.md").trim() else ""
    }
}
