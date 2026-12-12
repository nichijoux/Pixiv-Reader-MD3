package com.pixiv.reader.feature.viewer

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.WebIllustPage
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.download.DownloadQueue
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.download.UgoiraExportWorker
import com.pixiv.reader.core.network.illust.IllustDownloadWorker
import com.pixiv.reader.core.network.favorite.BookmarkEditor
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.message.MessageViewModel
import com.pixiv.reader.core.network.monitor.NetworkMonitor
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.network.ugoira.UgoiraState
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * 全屏查看器：多图横滑 / 动图 / 预览·原图 / 壁纸 / 收藏 / 当前页与动图导出下载。
 * illustId 与初始 page 来自 SavedStateHandle（与路由参数名一一对应）。
 */
@HiltViewModel
class ViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
    private val downloadEntryDao: DownloadEntryDao,
    private val downloadClaimRegistry: com.pixiv.reader.core.network.download.DownloadClaimRegistry,
    private val ugoiraLoader: UgoiraLoader,
    private val userPreferences: UserPreferences,
    private val favoriteActions: FavoriteActions,
    private val networkMonitor: NetworkMonitor,
) : MessageViewModel() {

    private val illustId: Long = savedStateHandle.get<Long>("illustId") ?: 0L
    val initialPage: Int = savedStateHandle.get<Int>("page") ?: 0

    private val _illust = MutableStateFlow<Illust?>(null)
    val illust: StateFlow<Illust?> = _illust.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val _pages = MutableStateFlow<List<IllustPageInfo>>(emptyList())
    val pages: StateFlow<List<IllustPageInfo>> = _pages.asStateFlow()

    private val _ugoiraState = MutableStateFlow<UgoiraState>(UgoiraState.Idle)
    val ugoiraState: StateFlow<UgoiraState> = _ugoiraState.asStateFlow()

    /** 由详情 is_bookmarked 初始化，[toggleBookmark] 驱动转移。 */
    private val _bookmarkState = MutableStateFlow(ToggleUiState.OFF)
    val bookmarkState: StateFlow<ToggleUiState> = _bookmarkState.asStateFlow()

    /** 弹层确认按钮共用此标志禁用（防连点）；一键收藏走 [_bookmarkState] 独立防连点。 */
    private val _isEditorSaving = MutableStateFlow(false)
    val isEditorSaving: StateFlow<Boolean> = _isEditorSaving.asStateFlow()

    private val _isOriginal = MutableStateFlow(false)
    val isOriginal: StateFlow<Boolean> = _isOriginal.asStateFlow()
    private var userToggledOriginal = false

    /** 与「我的」页浏览设置共用同一偏好。 */
    val viewerOrientation: StateFlow<ViewerOrientation> =
        userPreferences.viewerOrientation.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ViewerOrientation.HORIZONTAL)
    val volumeKeyPaging: StateFlow<Boolean> =
        userPreferences.viewerVolumeKeyPaging.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val bookmarkEditor = BookmarkEditor(
        scope = viewModelScope,
        currentApi = { pixivRepository.api },
        targetType = "illust",
        targetId = { illustId },
        uid = { pixivRepository.pixivApi.session.loggedInUid },
    )

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            val quality = runCatching { userPreferences.detailImageQuality.first() }
                .getOrDefault(DetailImageQuality.LARGE)
            val shouldOriginal = IllustDisplayConfig(
                detailQuality = quality,
                isUnmeteredNetwork = networkMonitor.isUnmetered.value,
            ).shouldUseOriginalDetail()
            if (shouldOriginal && !userToggledOriginal) {
                _isOriginal.value = true
            }
        }
        // 同步跨页收藏覆写流，防止从详情或列表变更后查看器心形图标过时。
        viewModelScope.launch {
            favoriteActions.illustBookmarks
                .map { it[illustId] }
                .distinctUntilChanged()
                .collect { bookmarked ->
                    if (illustId <= 0L || bookmarked == null || _illust.value?.id != illustId) return@collect
                    if (!_bookmarkState.value.inFlight && _bookmarkState.value.isOn != bookmarked) {
                        _bookmarkState.value = ToggleUiState.from(bookmarked)
                        bookmarkEditor.onTargetLoaded(bookmarked)
                    }
                }
        }
        load()
    }

    /**
     * 加载作品、页面和动图数据，并将网页尺寸合并到同一次加载的页面列表。
     */
    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            _loadError.value = null
            // 尺寸可并发获取，详情成功发布页面后再取结果进行合并。
            val sizes = async { loadRealSizes() }
            val ill = try {
                pixivRepository.api.getIllust(illustId).illust
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _loadError.value = e.message.orEmpty().ifBlank { "load_failed" }
                sendMessage(
                    UiMessage(
                        R.string.viewer_msg_load_failed_reason,
                        listOf(e.message.orEmpty()),
                        type = com.pixiv.reader.core.common.MessageType.ERROR,
                    ),
                )
                null
            }
            if (ill == null) {
                sizes.cancel()
                _isLoading.value = false
                return@launch
            }
            currentCoroutineContext().ensureActive()
            _isLoading.value = false
            val previousPages = _pages.value
            val pages = ill.toPages().mapIndexed { index, page ->
                val previous = previousPages.getOrNull(index)
                previous?.takeIf { it.hasSameImageAs(page) } ?: page
            }
            _illust.value = ill
            _pages.value = pages.ifEmpty { _pages.value }
            val bookmarked = ill.is_bookmarked == true
            _bookmarkState.value = ToggleUiState.from(bookmarked)
            favoriteActions.setIllustBookmarkState(ill.id, bookmarked)
            bookmarkEditor.onTargetLoaded(bookmarked)
            if (ill.isGif()) {
                _ugoiraState.value = UgoiraState.Loading()
                launch { loadUgoira() }
            } else {
                _ugoiraState.value = UgoiraState.Idle
            }

            val realSizes = sizes.await()
            currentCoroutineContext().ensureActive()
            // 网页尺寸模型无 URL；只有同作品页数一致时，才按接口页序匹配，并保留解码期已回填的尺寸。
            val latestPages = _pages.value
            if (latestPages.isNotEmpty() && latestPages.size == realSizes.size) {
                _pages.value = latestPages.mapIndexed { index, page ->
                    val size = realSizes[index]
                    if (size.width > 0 && size.height > 0) {
                        page.copy(width = size.width, height = size.height)
                    } else {
                        page
                    }
                }
            }
        }
    }

    private suspend fun loadRealSizes(): List<WebIllustPage> = try {
        pixivRepository.webApi.getIllustPages(illustId).body.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // 尺寸补充失败时保留 app-api 已给出的页面。
        Log.w(TAG, "获取页面尺寸失败", e)
        emptyList()
    }

    /**
     * 图片解码完成后回填真实宽高，消除 Web 尺寸接口受限/失败时的空白黑边；
     * 已有比例误差在 1% 以内时跳过写回，避免无谓重组。
     */
    fun onPageSizeResolved(index: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val current = _pages.value
        val page = current.getOrNull(index) ?: return
        val newRatio = width.toFloat() / height.toFloat()
        if (page.width > 0 && page.height > 0) {
            val oldRatio = page.width.toFloat() / page.height.toFloat()
            if (kotlin.math.abs(oldRatio - newRatio) <= 0.01f) return
        }
        val updated = current.toMutableList()
        updated[index] = page.copy(width = width, height = height)
        _pages.value = updated
    }

    /**
     * 读动图帧，仅在所属加载任务仍有效时发布。
     */
    private suspend fun loadUgoira() {
        val frames = try {
            ugoiraLoader.prepare(illustId).orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "读取动图失败", e)
            emptyList()
        }
        // 刷新或退出后，旧任务不得发布帧或发送失败通知。
        currentCoroutineContext().ensureActive()
        if (frames.isEmpty()) {
            _ugoiraState.value = UgoiraState.Failed
            sendMessage(UiMessage(R.string.viewer_msg_ugoira_load_failed))
        } else {
            _ugoiraState.value = UgoiraState.Ready(frames)
        }
    }

    /**
     * [ToggleUiState] 状态机：进行中保留旧文案禁用防连点，失败回滚；断网自动入队待同步。
     * 成功静默（图标即时反馈），仅刷新收藏态与编辑器回显；失败发通知。
     */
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
                favoriteActions.setIllustBookmarkState(illustId, true)
                bookmarkEditor.close()
            },
        ) { bookmarkEditor.save() }
    }

    fun toggleOriginal() {
        userToggledOriginal = true
        _isOriginal.value = !_isOriginal.value
        viewModelScope.launch {
            sendMessage(UiMessage(if (_isOriginal.value) R.string.viewer_msg_loaded_original else R.string.viewer_msg_switched_preview))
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

    /**
     * 下载当前页图并交给系统设置壁纸。
     */
    fun wallpaper(page: IllustPageInfo) {
        val url = page.originalUrl ?: page.displayUrl
        if (url.isNullOrBlank()) {
            trySendMessage(UiMessage(R.string.viewer_msg_wallpaper_failed_generic))
            return
        }
        viewModelScope.launch {
            sendMessage(UiMessage(R.string.viewer_msg_wallpaper_setting))
            try {
                withContext(Dispatchers.IO) {
                    // 原始响应写到临时文件，避免压缩数据和解码位图同时占用堆内存。
                    val file = File.createTempFile("wallpaper_", ".img", context.cacheDir)
                    try {
                        pixivRepository.imageClient.newCall(Request.Builder().url(url).build())
                            .execute()
                            .use { response ->
                                check(response.isSuccessful)
                                val body = checkNotNull(response.body)
                                file.outputStream().use { output ->
                                    body.byteStream().use { input -> input.copyTo(output) }
                                }
                            }
                        currentCoroutineContext().ensureActive()
                        val manager = WallpaperManager.getInstance(context)
                        val options = wallpaperDecodeOptions(file, manager)
                        val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path, options))
                        try {
                            currentCoroutineContext().ensureActive()
                            manager.setBitmap(bitmap)
                        } finally {
                            // 系统完成读取或设置失败后都释放位图。
                            bitmap.recycle()
                        }
                    } finally {
                        file.delete()
                    }
                }
                sendMessage(UiMessage(R.string.viewer_msg_wallpaper_set))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "设置壁纸失败", e)
                sendMessage(UiMessage(R.string.viewer_msg_wallpaper_failed_generic))
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "壁纸解码内存不足", e)
                sendMessage(UiMessage(R.string.viewer_msg_wallpaper_failed_generic))
            }
        }
    }

    /**
     * 只读图像头，按屏幕与系统建议壁纸尺寸计算二次幂采样率；图片头无有效宽高时抛错。
     */
    private fun wallpaperDecodeOptions(file: File, manager: WallpaperManager): BitmapFactory.Options {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0)
        val metrics = context.resources.displayMetrics
        val width = maxOf(metrics.widthPixels, manager.desiredMinimumWidth, 1)
        val height = maxOf(metrics.heightPixels, manager.desiredMinimumHeight, 1)
        // 常规图片尽量保持目标尺寸，极端长宽比以像素预算限制分配。
        val maxPixels = maxOf(12_000_000L, width.toLong() * height)
        var sample = 1
        while (sample <= minOf(bounds.outWidth, bounds.outHeight) / 2) {
            val next = sample * 2
            val coversTarget = bounds.outWidth / next >= width && bounds.outHeight / next >= height
            val exceedsBudget = (bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > maxPixels
            if (!coversTarget && !exceedsBudget) break
            sample = next
        }
        return BitmapFactory.Options().apply { inSampleSize = sample }
    }

    /**
     * 走 [IllustDownloadWorker] 单页任务（后台执行，切走页面不中断）；入队即建「待同步」索引条目。
     */
    fun download(page: IllustPageInfo) {
        // 宽高可能刚被网页结果补齐，按地址定位同一张图。
        val index = _pages.value.indexOfFirst { it.hasSameImageAs(page) }.coerceAtLeast(0)
        val illust = _illust.value
        trySendMessage(UiMessage(R.string.viewer_msg_download_started))
        enqueueDownload(
            entry = DownloadEntryEntity(
                targetId = illustId,
                targetType = "illust",
                title = illust?.title,
                coverUrl = illust?.bestCoverUrl,
                pageCount = _pages.value.size,
                width = illust?.width ?: 0,
                height = illust?.height ?: 0,
                payloadJson = illust?.snapshotPayload(),
            ),
            request = OneTimeWorkRequestBuilder<IllustDownloadWorker>()
                .setInputData(
                    workDataOf(
                        IllustDownloadWorker.KEY_ILLUST_ID to illustId,
                        IllustDownloadWorker.KEY_PAGE_INDEX to index.toLong(),
                    ),
                )
                .setConstraints(DownloadQueue.networkConstraints())
                .addTag(DownloadQueue.workTag("illust", illustId, "", ""))
                .addTag(DownloadQueue.ownerTag(pixivRepository.pixivApi.session.loggedInUid))
                .build(),
        )
    }

    /**
     * MP4 / ZIP 帧包后台导出（Range 断点续传 + 有限重试），进度见下载管理页。
     */
    fun downloadGif(format: UgoiraExportFormat) {
        val illust = _illust.value
        enqueueDownload(
            entry = DownloadEntryEntity(
                targetId = illustId,
                targetType = "ugoira",
                title = illust?.title,
                coverUrl = illust?.bestCoverUrl,
                format = format.format,
                width = illust?.width ?: 0,
                height = illust?.height ?: 0,
                payloadJson = illust?.snapshotPayload(),
            ),
            request = OneTimeWorkRequestBuilder<UgoiraExportWorker>()
                .setInputData(
                    workDataOf(
                        UgoiraExportWorker.KEY_ILLUST_ID to illustId,
                        UgoiraExportWorker.KEY_FORMAT to format.format,
                    )
                )
                .setConstraints(DownloadQueue.networkConstraints())
                .addTag(DownloadQueue.workTag("ugoira", illustId, format.format, ""))
                .addTag(DownloadQueue.ownerTag(pixivRepository.pixivApi.session.loggedInUid))
                .build(),
        )
        viewModelScope.launch { sendMessage(UiMessage(R.string.viewer_msg_ugoira_export_started)) }
    }

    /**
     * 单页下载与动图导出同构：先写「待同步」索引条目（卡片立即可见，断网不丢），
     * 再入队 WorkManager 任务（网络约束：断网挂起，联网自动开始）。
     */
    private fun enqueueDownload(entry: DownloadEntryEntity, request: OneTimeWorkRequest) {
        val workTag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        viewModelScope.launch {
            try {
                // 与认领表共用原子边界，防止覆写正在进行的批量下载条目。
                val canEnqueue = DownloadQueue.markPendingIfFree(downloadEntryDao, downloadClaimRegistry, entry)
                if (!canEnqueue) return@launch
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(workTag, ExistingWorkPolicy.KEEP, request)
                    .await()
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

/**
 * 忽略网页补齐的尺寸，只比图片地址（download 据此定位同一张图）。
 */
private fun IllustPageInfo.hasSameImageAs(other: IllustPageInfo): Boolean =
    originalUrl == other.originalUrl && displayUrl == other.displayUrl
