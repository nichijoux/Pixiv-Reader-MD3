package com.pixiv.reader.feature.viewer

import android.content.Context
import com.pixiv.reader.core.common.media.setWallpaperFromFile
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.WebIllustPage
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.network.download.IllustDownloadLauncher
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.common.config.Tour
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.favorite.BookmarkEditorFactory
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.monitor.NetworkMonitor
import com.pixiv.reader.core.data.IllustRepository
import com.pixiv.reader.core.data.withPageSizes
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 全屏查看器：多图横滑 / 动图 / 预览·原图 / 壁纸 / 收藏 / 当前页与动图导出下载。
 * illustId 与初始 page 来自 SavedStateHandle（与路由参数名一一对应）。
 */
@HiltViewModel
class ViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val illustrations: IllustRepository,
    private val session: SessionManager,
    editors: BookmarkEditorFactory,
    private val downloads: IllustDownloadLauncher,
    private val ugoiraLoader: UgoiraLoader,
    private val userPreferences: UserPreferences,
    private val favoriteActions: FavoriteActions,
    private val networkMonitor: NetworkMonitor,
) : MessageViewModel() {

    private val illustId: Long = savedStateHandle.get<Long>("illustId") ?: 0L
    val initialPage: Int = savedStateHandle.get<Int>("page") ?: 0

    private var illust: Illust? = null
    private val _content = MutableStateFlow<LoadState<List<ViewerPage>>>(LoadState.Loading)
    val content = _content.asStateFlow()

    /** 由详情 is_bookmarked 初始化，[toggleBookmark] 驱动转移。 */
    private val _bookmarkState = MutableStateFlow(ToggleUiState.OFF)
    val bookmarkState: StateFlow<ToggleUiState> = _bookmarkState.asStateFlow()

    /** 弹层确认按钮共用此标志禁用（防连点）；一键收藏走 [_bookmarkState] 独立防连点。 */
    private val _isEditorSaving = MutableStateFlow(false)
    val isEditorSaving: StateFlow<Boolean> = _isEditorSaving.asStateFlow()

    val display = combine(
        userPreferences.illustDisplay.catch { emit(IllustDisplayConfig()) }, networkMonitor.isUnmetered,
    ) { display, unmetered ->
        display.copy(isUnmeteredNetwork = unmetered)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IllustDisplayConfig())

    /** 与「我的」页浏览设置共用同一偏好。 */
    val viewerOrientation: StateFlow<ViewerOrientation> =
        userPreferences.viewerOrientation.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ViewerOrientation.HORIZONTAL)
    val volumeKeyPaging: StateFlow<Boolean> =
        userPreferences.viewerVolumeKeyPaging.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val tapPaging: StateFlow<Boolean> =
        userPreferences.viewerTapPaging.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    private val ownerGeneration = session.snapshot().generation
    private val tourOwner = session.loggedInUid
    val gestureHintComplete: StateFlow<Boolean> = userPreferences.tours(tourOwner)
        .map { !Tour.VIEWER.visible(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val bookmarkEditor = editors.create(viewModelScope, "illust") { illustId }

    private var loadJob: Job? = null

    init {
        // 同步跨页收藏覆写流，防止从详情或列表变更后查看器心形图标过时。
        viewModelScope.launch {
            favoriteActions.illustBookmarks
                .map { it[illustId] }
                .distinctUntilChanged()
                .collect { bookmarked ->
                    if (illustId <= 0L || bookmarked == null || illust?.id != illustId) return@collect
                    if (!_bookmarkState.value.inFlight && _bookmarkState.value.isOn != bookmarked) {
                        _bookmarkState.value = ToggleUiState.from(bookmarked)
                        bookmarkEditor.onTargetLoaded(bookmarked)
                    }
                }
        }
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val previous = (_content.value as? LoadState.Content)?.data?.map { it.info }.orEmpty()
            _content.value = LoadState.Loading
            val sizes = async { loadRealSizes() }
            try {
                val item = illustrations.detail(illustId)
                currentCoroutineContext().ensureActive()
                val pages = item?.toPages().orEmpty().resolveViewerPages(previous)
                if (item == null || (!item.isGif() && pages.isEmpty())) {
                    sizes.cancel()
                    _content.value = LoadState.Error()
                    return@launch
                }
                if (session.snapshot().generation != ownerGeneration) return@launch
                illust = item
                val work = item.work()
                _content.value = LoadState.Content(work.viewerPages(loaded = pages))
                val bookmarked = favoriteActions.illustBookmarks.value[item.id] ?: work.bookmarked
                _bookmarkState.value = ToggleUiState.from(bookmarked)
                favoriteActions.setIllustBookmarkState(item.id, bookmarked)
                bookmarkEditor.onTargetLoaded(bookmarked)
                val measured = pages.withPageSizes(sizes.await(), requireSameCount = true)
                currentCoroutineContext().ensureActive()
                if (measured !== pages && session.snapshot().generation == ownerGeneration) {
                    _content.value = LoadState.Content(work.viewerPages(loaded = measured))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sizes.cancel()
                currentCoroutineContext().ensureActive()
                _content.value = LoadState.Error(e.message?.takeIf(String::isNotBlank))
            }
        }
    }

    private suspend fun loadRealSizes(): List<WebIllustPage> = try {
        illustrations.pageSizes(illustId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // 尺寸补充失败时保留 app-api 已给出的页面。
        Log.w(TAG, "获取页面尺寸失败", e)
        emptyList()
    }

    internal suspend fun animation() = ugoiraLoader.prepare(illustId)

    internal fun animationFailed(error: Exception) {
        Log.w(TAG, "读取动图失败", error)
        trySendMessage(UiMessage(R.string.viewer_msg_ugoira_load_failed))
    }

    fun toggleBookmark() {
        runToggle(
            _bookmarkState,
            addedRes = null,
            removedRes = null,
        ) { target ->
            favoriteActions.toggleIllustFavorite(illustId, target).onSuccess {
                bookmarkEditor.onTargetLoaded(target)
            }
        }
    }

    /** 成功后刷新收藏态、关闭弹层并提示；期间以 [_isEditorSaving] 防连点。 */
    fun saveBookmarkEditor() {
        runActionNotified(
            _isEditorSaving,
            CoreR.string.core_msg_bookmark_updated,
            {
                _bookmarkState.value = ToggleUiState.ON
                bookmarkEditor.close()
            },
        ) { bookmarkEditor.save() }
    }

    fun originalChanged(next: Boolean) {
        viewModelScope.launch {
            sendMessage(UiMessage(if (next) R.string.viewer_msg_loaded_original else R.string.viewer_msg_switched_preview))
        }
    }

    fun setViewerOrientation(orientation: ViewerOrientation) {
        viewModelScope.launch {
            userPreferences.setViewerOrientation(orientation)
        }
    }

    fun setVolumeKeyPaging(enabled: Boolean) {
        viewModelScope.launch {
            userPreferences.setViewerVolumeKeyPaging(enabled)
        }
    }

    fun setTapPaging(enabled: Boolean) {
        viewModelScope.launch {
            userPreferences.setViewerTapPaging(enabled)
        }
    }

    fun dismissGestureHint() {
        viewModelScope.launch {
            userPreferences.updateTours(tourOwner, Tour.VIEWER::complete)
        }
    }

    fun wallpaper(url: String) {
        fun current() = session.snapshot().generation == ownerGeneration
        if (!current()) return
        viewModelScope.launch {
            sendMessage(UiMessage(R.string.viewer_msg_wallpaper_setting))
            try {
                withContext(Dispatchers.IO) {
                    // 原始响应写到临时文件，避免压缩数据和解码位图同时占用堆内存。
                    val file = File.createTempFile("wallpaper_", ".img", context.cacheDir)
                    try {
                        illustrations.saveImage(url, file)
                        currentCoroutineContext().ensureActive()
                        if (!setWallpaperFromFile(context, file, valid = ::current)) {
                            if (!current()) throw CancellationException("Wallpaper account changed")
                            error("Wallpaper unavailable")
                        }
                    } finally {
                        file.delete()
                    }
                }
                if (current()) sendMessage(UiMessage(R.string.viewer_msg_wallpaper_set))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current()) return@launch
                Log.w(TAG, "设置壁纸失败", e)
                sendMessage(UiMessage(R.string.viewer_msg_wallpaper_failed_generic))
            } catch (e: OutOfMemoryError) {
                if (!current()) return@launch
                Log.w(TAG, "壁纸解码内存不足", e)
                sendMessage(UiMessage(R.string.viewer_msg_wallpaper_failed_generic))
            }
        }
    }

    fun download(index: Int) {
        val pages = (_content.value as? LoadState.Content)?.data ?: return
        if (index in pages.indices) enqueueDownload(index, pages.size)
    }

    fun downloadGif(format: UgoiraExportFormat) = enqueueDownload(animation = format)

    private fun enqueueDownload(pageIndex: Int? = null, count: Int = 0, animation: UgoiraExportFormat? = null) {
        val item = illust ?: return
        if (session.snapshot().generation != ownerGeneration) return
        val entry = DownloadEntryEntity(
            targetId = illustId,
            targetType = if (animation == null) "illust" else "ugoira",
            title = item.title,
            coverUrl = item.bestCoverUrl,
            width = item.width,
            height = item.height,
            payloadJson = item.snapshotPayload(),
        ).let { if (animation == null) it.copy(pageCount = count) else it.copy(format = animation.format) }
        val ownerUid = session.loggedInUid
        viewModelScope.launch {
            try {
                val message = when {
                    !downloads.enqueue(entry, ownerUid, pageIndex) -> CoreR.string.core_msg_batch_selected_all_done
                    entry.targetType == "ugoira" -> R.string.viewer_msg_ugoira_export_started
                    else -> R.string.viewer_msg_download_started
                }
                sendMessage(UiMessage(message))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty())))
            }
        }
    }

    private companion object {
        const val TAG = "ViewerViewModel"
    }
}
