package com.pixiv.reader.core.detail.state

import kotlinx.coroutines.flow.map
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.download.IllustDownloadLauncher
import com.pixiv.reader.core.network.favorite.BookmarkEditorFactory
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.data.IllustRepository
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.data.withPageSizes
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.network.ugoira.UgoiraState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val MAX_DETAIL_CACHE_SIZE = 12

data class IllustDetailUiState(
    val illustId: Long,
    val illust: Illust? = null,
    val pages: List<IllustPageInfo> = emptyList(),
    val isLoading: Boolean = true,
    val error: UiMessage? = null,
)

/**
 * 插画详情路由与排行右栏共用。
 * illustId 取自 SavedStateHandle；排行右栏无该参数（=0）不预载，由 [switchTo] 驱动加载。
 */
@HiltViewModel
class IllustViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val illustrations: IllustRepository,
    private val session: SessionManager,
    private val authors: UserRepository,
    private val series: SeriesRepository,
    editors: BookmarkEditorFactory,
    private val ugoiraLoader: UgoiraLoader,
    private val downloads: IllustDownloadLauncher,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    val illustId: Long = savedStateHandle.get<Long>("illustId") ?: 0L

    val browseSession by lazy { com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore.consumeFor(illustId) }

    private val selection = DetailSelection(illustId)
    private val illustIdFlow = selection.id

    private val _uiState = MutableStateFlow(IllustDetailUiState(illustId))
    val uiState = _uiState.asStateFlow()

    private val _ugoiraState = MutableStateFlow<UgoiraState>(UgoiraState.Idle)
    val ugoiraState: StateFlow<UgoiraState> = _ugoiraState.asStateFlow()

    private val _bookmarkState = MutableStateFlow(ToggleUiState.OFF)
    val bookmarkState: StateFlow<ToggleUiState> = _bookmarkState.asStateFlow()

    private val _isEditorSaving = MutableStateFlow(false)
    val isEditorSaving: StateFlow<Boolean> = _isEditorSaving.asStateFlow()

    private val _authorFollowState = MutableStateFlow(ToggleUiState.OFF)
    val authorFollowState: StateFlow<ToggleUiState> = _authorFollowState.asStateFlow()

    private val _seriesWatchlistState = MutableStateFlow(ToggleUiState.OFF)
    val seriesWatchlistState: StateFlow<ToggleUiState> = _seriesWatchlistState.asStateFlow()

    private var relatedFilter = ContentFilterConfig()
    val relatedPaged = PagedState<Illust>(accepts = { relatedFilter.accepts(it) }, keySelector = { it.id })

    val bookmarkEditor = editors.create(viewModelScope, "illust") { illustIdFlow.value }

    private var loadJob: Job? = null
    private var relatedLoadJob: Job? = null

    /** 横滑切图返回近期浏览项时秒出缓存快照（上限 12 项，防内存无界增长）。 */
    private data class CachedIllustDetail(
        val illust: Illust,
        val pages: List<IllustPageInfo>,
    )

    private val detailCache = object : LinkedHashMap<Long, CachedIllustDetail>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, CachedIllustDetail>?): Boolean =
            size > MAX_DETAIL_CACHE_SIZE
    }

    fun cachedIllust(id: Long): Illust? = detailCache[id]?.illust

    init {
        // 同步跨页收藏与关注覆写流（如从全屏查看器或列表卡片操作后返回详情页时实时更新）。
        viewModelScope.launch {
            combine(illustIdFlow, favoriteActions.illustBookmarks) { id, map -> id to map[id] }
                .distinctUntilChanged().collect { (id, bookmarked) ->
                    if (id > 0L && bookmarked != null && _uiState.value.illust?.id == id &&
                        !_bookmarkState.value.inFlight && _bookmarkState.value.isOn != bookmarked
                    ) {
                        _bookmarkState.value = ToggleUiState.from(bookmarked)
                        bookmarkEditor.onTargetLoaded(bookmarked)
                    }
                }
        }
        observeToggle(uiState.map { it.illust?.user?.id }, favoriteActions.followStates, _authorFollowState)
        observeToggle(uiState.map { it.illust?.series?.id }, favoriteActions.mangaWatchlist, _seriesWatchlistState)
        // 详情路由必有 id；排行右栏（无路由参数）不预载，等 switchTo
        if (illustId > 0L) load()
    }

    /** 排行右栏或详情页横滑切换选中项时调用；命中近期缓存时秒出，未命中则清空旧状态并重新加载。 */
    fun switchTo(id: Long) {
        if (!selection.switchTo(id)) return
        bookmarkEditor.close()
        loadJob?.cancel()
        relatedLoadJob?.cancel()
        relatedLoadJob = null
        _ugoiraState.value = UgoiraState.Idle
        _isEditorSaving.value = false
        _seriesWatchlistState.value = ToggleUiState.OFF
        relatedPaged.reset()

        val cached = detailCache[id]
        if (cached != null) {
            val ill = cached.illust
            _uiState.value = IllustDetailUiState(id, ill, cached.pages, isLoading = false)
            val bookmarked = favoriteActions.illustBookmarks.value[id] ?: (ill.is_bookmarked == true)
            _bookmarkState.value = ToggleUiState.from(bookmarked)
            bookmarkEditor.onTargetLoaded(bookmarked)
            _authorFollowState.value = favoriteActions.followStates.value[ill.user?.id]
                ?: ToggleUiState.from(ill.user?.is_followed == true)
            loadJob = viewModelScope.launch {
                ill.series?.id?.takeIf { it > 0L }?.let { seriesId ->
                    launch { loadSeriesWatchlistState(seriesId) }
                }
                recordHistory(ill)
                loadRelated()
                if (ill.isGif()) launch { loadUgoira(id) }
            }
            return
        }

        _uiState.value = IllustDetailUiState(id)
        _bookmarkState.value = ToggleUiState.OFF
        bookmarkEditor.onTargetLoaded(false)
        _authorFollowState.value = ToggleUiState.OFF
        load()
    }

    /** 附属请求挂在同一任务下，随作品切换一起取消。 */
    fun load() {
        val requestedId = illustIdFlow.value
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            selection.load(
                fetch = illustrations::detail,
                show = publish@{ ill, _ ->
                    if (ill == null) {
                        val error = UiMessage(CoreR.string.core_illust_load_failed)
                        _uiState.update { it.copy(isLoading = false, error = error) }
                        return@publish
                    }
                    val resolvedPages = ill.toPages()
                    _uiState.value = IllustDetailUiState(requestedId, ill, resolvedPages, isLoading = false)
                    detailCache[ill.id] = CachedIllustDetail(ill, resolvedPages)
                    val bookmarked = favoriteActions.illustBookmarks.value[ill.id] ?: (ill.is_bookmarked == true)
                    _bookmarkState.value = ToggleUiState.from(bookmarked)
                    favoriteActions.setIllustBookmarkState(ill.id, bookmarked)
                    bookmarkEditor.onTargetLoaded(bookmarked)
                    // 先展示详情随附的关注态，再用对应作者和系列的详情各自校正。
                    _authorFollowState.value = favoriteActions.followStates.value[ill.user?.id]
                        ?: ToggleUiState.from(ill.user?.is_followed == true)
                    ill.user?.id?.let { userId -> launch { loadAuthorFollowState(userId) } }
                    ill.series?.id?.takeIf { it > 0L }?.let { seriesId ->
                        launch { loadSeriesWatchlistState(seriesId) }
                    }
                    recordHistory(ill)
                    loadRelated()
                    launch { loadRealSizes(requestedId) }
                    if (ill.isGif()) launch { loadUgoira(requestedId) }
                },
                failed = { e ->
                    val error = loadFailureMessage(
                        e,
                        CoreR.string.core_illust_load_failed_reason,
                        CoreR.string.core_illust_load_failed,
                    )
                    _uiState.update { it.copy(isLoading = false, error = error) }
                },
            )
        }
    }

    /** 独立任务写入，保存历史卡片渲染所需的完整快照。 */
    private fun recordHistory(ill: Illust) {
        viewModelScope.launch {
            try {
                // 浏览过的作品即使随即切换也保留，在同一事务内原子去重置顶。
                illustrations.recordVisit(ill)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "记录插画浏览历史失败", e)
            }
        }
    }

    /** 作品内嵌的关注态可能过期，用作者详情校正。 */
    private suspend fun loadAuthorFollowState(userId: Long) {
        try {
            val current = favoriteActions.connectionCheck()
            val followed = authors.followed(userId) ?: return
            currentCoroutineContext().ensureActive()
            if (!current() || uiState.value.illust?.user?.id != userId) return
            _authorFollowState.value = favoriteActions.setUserFollowState(userId, followed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 作者详情失败时继续沿用作品内嵌的关注态。
            Log.w(TAG, "更新作者关注状态失败", e)
        }
    }

    /** [ToggleUiState] 状态机：进行中保留旧文案并禁用防连点，失败回滚。 */
    fun toggleFollowAuthor() {
        val userId = _uiState.value.illust?.user?.id ?: return
        runToggle(
            _authorFollowState,
            CoreR.string.core_msg_followed_author,
            CoreR.string.core_msg_unfollowed,
            isCurrent = selection.currentCheck(),
        ) { favoriteActions.toggleFollowUser(userId, it) }
    }

    private suspend fun loadSeriesWatchlistState(seriesId: Long) {
        try {
            val watching = series.manga(seriesId)
                .illust_series_detail?.watchlist_added ?: return
            currentCoroutineContext().ensureActive()
            _seriesWatchlistState.value = favoriteActions.mangaWatchlist.value[seriesId] ?: ToggleUiState.from(watching)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "更新漫画系列追更状态失败", e)
        }
    }

    fun toggleSeriesWatchlist() {
        val seriesId = _uiState.value.illust?.series?.id ?: return
        runToggle(
            _seriesWatchlistState,
            CoreR.string.core_msg_watching_added,
            CoreR.string.core_msg_watching_removed,
            isCurrent = selection.currentCheck(),
        ) { favoriteActions.toggleMangaWatchlist(seriesId, it) }
    }

    /** 网页接口按原页序给尺寸，缺失项保留已有值。 */
    private suspend fun loadRealSizes(requestedId: Long) {
        try {
            val sizes = illustrations.pageSizes(requestedId)
            currentCoroutineContext().ensureActive()
            val resolved = _uiState.value.pages.withPageSizes(sizes, requireSameCount = false)
            _uiState.update { it.copy(pages = resolved) }
            detailCache[requestedId]?.let { detailCache[requestedId] = it.copy(pages = resolved) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "补齐插画页面尺寸失败", e)
        }
    }

    private suspend fun loadUgoira(requestedId: Long) {
        val scope = CoroutineScope(currentCoroutineContext())
        _ugoiraState.value = UgoiraState.Loading(0f)
        try {
            val frames = ugoiraLoader.prepare(requestedId) { progress ->
                // 回调来自 IO；纳入同一任务后，切换作品会取消正在排队的进度更新。
                scope.launch {
                    if (_ugoiraState.value is UgoiraState.Loading) {
                        _ugoiraState.value = UgoiraState.Loading(progress)
                    }
                }
            }
            scope.ensureActive()
            _ugoiraState.value = if (frames.isNullOrEmpty()) UgoiraState.Failed else UgoiraState.Ready(frames)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "加载插画动图失败", e)
            if (scope.isActive) _ugoiraState.value = UgoiraState.Failed
        }
    }

    fun updateRelatedFilter(filter: ContentFilterConfig) {
        if (filter == relatedFilter) return
        relatedFilter = filter
        relatedLoadJob?.cancel()
        relatedPaged.reset()
        if (_uiState.value.illust != null) loadRelated()
    }

    fun loadRelated() {
        if (relatedLoadJob?.isActive == true) return
        if (relatedPaged.hasPage.value && relatedPaged.error.value != null) {
            loadMoreRelated()
            return
        }
        val requestedId = illustIdFlow.value
        relatedLoadJob = viewModelScope.launch {
            // 请求固定使用发起时的 ID，切换时同时重置分页的游标代次。
            relatedPaged.loadInitial(
                fetch = { illustrations.related(requestedId) },
                fetchNext = { illustrations.related(requestedId, it) },
            )
        }
    }

    fun loadMoreRelated() {
        viewModelScope.launch { relatedPaged.loadMore() }
    }

    fun toggleRelatedFavorite(targetId: Long, nowFavorite: Boolean) {
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, targetId, nowFavorite)
    }

    /** 成功静默（图标即时反馈），仅失败发通知。 */
    fun toggleBookmark() {
        val id = illustIdFlow.value
        val current = selection.currentCheck()
        runToggle(
            _bookmarkState,
            addedRes = null,
            removedRes = null,
            isCurrent = current,
        ) { target ->
            favoriteActions.toggleIllustFavorite(id, target).onSuccess {
                // 收藏成功 → 编辑器回显当前设置；取消收藏 → 清空回显
                if (current()) bookmarkEditor.onTargetLoaded(target)
            }
        }
    }

    fun saveBookmarkEditor() {
        runActionNotified(
            _isEditorSaving,
            CoreR.string.core_msg_bookmark_updated,
            {
                _bookmarkState.value = ToggleUiState.ON
                bookmarkEditor.close()
            },
            isCurrent = selection.currentCheck(),
        ) { bookmarkEditor.save() }
    }

    fun download(ugoiraFormat: UgoiraExportFormat = UgoiraExportFormat.MP4) {
        // 固定目标及详情快照，避免切换右栏后下载记录写到其他作品。
        val targetId = illustIdFlow.value
        if (targetId <= 0L) return
        val illust = _uiState.value.illust
        val isGif = illust?.isGif() == true
        val targetType = if (isGif) "ugoira" else "illust"
        val format = if (isGif) ugoiraFormat.format else ""
        val ownerUid = session.loggedInUid
        val pending = DownloadEntryEntity(
            targetId = targetId,
            targetType = targetType,
            title = illust?.title,
            coverUrl = illust?.bestCoverUrl,
            format = format,
            pageCount = illust?.page_count ?: 0,
            width = illust?.width ?: 0,
            height = illust?.height ?: 0,
            status = DownloadEntryEntity.STATUS_PENDING,
            activeBatchId = null,
            authorId = illust?.user?.id?.takeIf { it > 0L },
            authorName = illust?.user?.name,
        )
        viewModelScope.launch {
            try {
                val message = if (downloads.enqueue(pending, ownerUid)) {
                    CoreR.string.core_illust_download_started
                } else {
                    CoreR.string.core_msg_batch_selected_all_done
                }
                sendMessage(UiMessage(message))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "插画下载入队失败", e)
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty())))
            }
        }
    }

    private companion object {
        const val TAG = "IllustViewModel"
    }
}
