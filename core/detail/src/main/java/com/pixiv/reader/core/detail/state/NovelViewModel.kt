package com.pixiv.reader.core.detail.state

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.ExportState
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.network.favorite.BookmarkEditorFactory
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.data.NovelRepository
import com.pixiv.reader.core.data.DownloadRepository
import com.pixiv.reader.core.network.novel.NovelDownloadLauncher
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.core.network.novel.acceptsChapter
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NovelDetailUiState(
    val novelId: Long,
    val novel: Novel? = null,
    val progress: ReadingProgressEntity? = null,
    val seriesNovels: List<Novel> = emptyList(),
    val isLoading: Boolean = true,
    val error: UiMessage? = null,
)

/**
 * 小说详情 ViewModel：详情 / 系列章节 / 阅读进度 / 收藏 / 追更（评论已独立）。
 */
@HiltViewModel
class NovelViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val novels: NovelRepository,
    private val records: DownloadRepository,
    session: SessionManager,
    private val authors: UserRepository,
    private val series: SeriesRepository,
    filters: Flow<FeedFilter>,
    editors: BookmarkEditorFactory,
    private val downloads: NovelDownloadLauncher,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    val directory = NovelDirectory(viewModelScope, filters, series::allChapters)
    private var preview: List<Novel> = emptyList()
    private val selection = DetailSelection(savedStateHandle.get<Long>("novelId") ?: 0L, "novel")
    private val requestedId get() = selection.id.value

    private val _uiState = MutableStateFlow(NovelDetailUiState(requestedId))
    val uiState = _uiState.asStateFlow()
    private val selectedNovel = uiState.map { it.novel }.distinctUntilChanged()

    private val _bookmarkState = MutableStateFlow(ToggleUiState.OFF)
    val bookmarkState: StateFlow<ToggleUiState> = _bookmarkState.asStateFlow()

    private val _isEditorSaving = MutableStateFlow(false)
    val isEditorSaving: StateFlow<Boolean> = _isEditorSaving.asStateFlow()

    private val _watchlistState = MutableStateFlow(ToggleUiState.OFF)
    val watchlistState: StateFlow<ToggleUiState> = _watchlistState.asStateFlow()

    private val _authorFollowState = MutableStateFlow(ToggleUiState.OFF)
    val authorFollowState: StateFlow<ToggleUiState> = _authorFollowState.asStateFlow()

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    val bookmarkEditor = editors.create(viewModelScope, "novel") { _uiState.value.novel?.id ?: requestedId }

    private var loadJob: Job? = null
    private var exportObserverJob: Job? = null

    init {
        viewModelScope.launch { directory.rules.collect { publishPreview() } }
        // 同步跨页小说收藏与作者关注覆写流，保证卡片与详情双向一致。
        viewModelScope.launch {
            combine(selectedNovel, favoriteActions.novelBookmarks) { current, map ->
                (current?.id ?: 0L).let { id -> id to map[id] }
            }.distinctUntilChanged().collect { (targetId, bookmarked) ->
                if (targetId > 0L && bookmarked != null &&
                    !_bookmarkState.value.inFlight && _bookmarkState.value.isOn != bookmarked
                ) {
                    _bookmarkState.value = ToggleUiState.from(bookmarked)
                    bookmarkEditor.onTargetLoaded(bookmarked)
                }
            }
        }
        observeToggle(selectedNovel.map { it?.user?.id }, favoriteActions.followStates, _authorFollowState)
        observeToggle(selectedNovel.map { it?.series?.id }, favoriteActions.novelWatchlist, _watchlistState)
        // 详情路由必有 id；排行右栏（无路由参数）不预载，等 switchTo
        if (requestedId > 0L) load()
    }

    /** 排行右栏切换选中项时调用；先清空旧状态避免加载期间错位。 */
    fun switchTo(id: Long) {
        if (!selection.switchTo(id)) return
        bookmarkEditor.close()
        exportObserverJob?.cancel()
        preview = emptyList()
        directory.reset(null)
        _uiState.value = NovelDetailUiState(id)
        _bookmarkState.value = ToggleUiState.OFF
        _isEditorSaving.value = false
        bookmarkEditor.onTargetLoaded(false)
        _watchlistState.value = ToggleUiState.OFF
        _authorFollowState.value = ToggleUiState.OFF
        _exportState.value = ExportState.Idle
        load()
    }

    fun load() {
        val id = requestedId
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            selection.load(
                fetch = novels::detail,
                show = publish@{ detail, current ->
                    if (detail == null) {
                        val error = UiMessage(CoreR.string.core_novel_load_failed)
                        _uiState.update { it.copy(isLoading = false, error = error) }
                        return@publish
                    }
                    directory.reset(detail.series?.id?.takeIf { it > 0 })
                    preview = emptyList()
                    _uiState.update { it.copy(novel = detail, seriesNovels = emptyList()) }
                    val bookmarked = favoriteActions.novelBookmarks.value[detail.id] ?: (detail.is_bookmarked == true)
                    _bookmarkState.value = ToggleUiState.from(bookmarked)
                    favoriteActions.setNovelBookmarkState(detail.id, bookmarked)
                    bookmarkEditor.onTargetLoaded(bookmarked)
                    // 详情内嵌 user.is_followed 可能缺失，用 user/detail 权威刷新关注态（失败保留内嵌值）
                    _authorFollowState.value = favoriteActions.followStates.value[detail.user?.id]
                        ?: ToggleUiState.from(detail.user?.is_followed == true)
                    detail.user?.id?.let { loadAuthorFollowState(it, current) }
                    recordHistory(detail)
                    val progress = novels.onlineProgress(id)
                    if (!current()) return@publish
                    _uiState.update { it.copy(progress = progress, isLoading = false) }
                    loadSeries(detail, current)
                },
                failed = { e ->
                    val error = loadFailureMessage(
                        e,
                        CoreR.string.core_novel_load_failed_reason,
                        CoreR.string.core_novel_load_failed,
                    )
                    _uiState.update { it.copy(isLoading = false, error = error) }
                },
            )
        }
    }

    private fun recordHistory(detail: Novel) {
        viewModelScope.launch { runCatching { novels.recordVisit(detail) } }
    }

    private fun publishPreview() {
        val rules = directory.rules.value ?: return
        _uiState.update { it.copy(seriesNovels = preview.filter(rules::acceptsChapter)) }
    }

    private fun loadSeries(detail: Novel, current: () -> Boolean) {
        val seriesId = detail.series?.id?.takeIf { it > 0 } ?: return
        viewModelScope.launch {
            runCatching { series.novel(seriesId) }
                .onSuccess { resp ->
                    if (!current()) return@onSuccess
                    directory.rememberFirstPage(seriesId, resp)
                    preview = resp.items
                    publishPreview()
                    _watchlistState.value = favoriteActions.novelWatchlist.value[seriesId]
                        ?: ToggleUiState.from(resp.novel_series_detail?.watchlist_added == true)
                }
        }
    }

    /** 收藏 id 取自当前展示小说（排行右栏路由 novelId=0）。 */
    fun toggleBookmark() {
        val current = selection.currentCheck()
        val id = _uiState.value.novel?.id ?: requestedId
        runToggle(
            _bookmarkState,
            CoreR.string.core_msg_bookmarked,
            CoreR.string.core_msg_unbookmarked,
            isCurrent = current,
        ) { target ->
            favoriteActions.toggleNovelFavorite(id, target).onSuccess {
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

    fun toggleWatchlist() {
        val seriesId = _uiState.value.novel?.series?.id ?: return
        runToggle(
            _watchlistState,
            CoreR.string.core_msg_watching_added,
            CoreR.string.core_msg_watching_removed,
            isCurrent = selection.currentCheck(),
        ) { favoriteActions.toggleNovelWatchlist(seriesId, it) }
    }

    // ── 关注作者 ─────────────────────────────────────────────────────────────

    /** best-effort：失败保留内嵌值，并校验目标未切换。 */
    private fun loadAuthorFollowState(userId: Long, current: () -> Boolean) {
        viewModelScope.launch {
            val connected = favoriteActions.connectionCheck()
            runCatching { authors.detail(userId) }
                .onSuccess { resp ->
                    if (!current() || !connected()) return@onSuccess
                    resp.user?.is_followed?.let { followed ->
                        _authorFollowState.value = favoriteActions.setUserFollowState(userId, followed)
                    }
                }
        }
    }

    fun toggleFollowAuthor() {
        val userId = _uiState.value.novel?.user?.id ?: return
        runToggle(
            _authorFollowState,
            CoreR.string.core_msg_followed_author,
            CoreR.string.core_msg_unfollowed,
            isCurrent = selection.currentCheck(),
        ) { favoriteActions.toggleFollowUser(userId, it) }
    }

    // ── 下载 / 导出 ──────────────────────────────────────────────────────────

    private val downloadOwner = session.loggedInUid

    // 按完整复合主键观察，避免其他格式的完成记录提前结束等待。
    fun export(formatName: String, selected: SeriesSelection<Novel>?) {
        val detail = _uiState.value.novel ?: return
        if (_exportState.value.isRunning) return
        if (selected != null && directory.anchorFor(selected) == null) return
        val seriesId = if (selected == null) null else detail.series?.id?.takeIf { it > 0 } ?: return
        val ids = selected?.takeUnless { it.whole }?.chapters?.map(Novel::id).orEmpty()
        _exportState.value = ExportState.Running(context.getString(CoreR.string.core_msg_export_queued))
        exportObserverJob?.cancel()
        val current = selection.currentCheck()
        exportObserverJob = viewModelScope.launch {
            try {
                val scopeKey = downloads.enqueue(detail, seriesId, ids, formatName, downloadOwner)
                if (!current()) return@launch
                if (scopeKey == null) {
                    trySendMessage(UiMessage(CoreR.string.core_msg_batch_selected_all_done))
                    return@launch
                }
                trySendMessage(UiMessage(CoreR.string.core_msg_export_queued))
                records.awaitNovelExport(detail.id, formatName, scopeKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current()) return@launch
                trySendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty())))
            } finally {
                if (current()) _exportState.value = ExportState.Idle
            }
        }
    }
}
