package com.pixiv.reader.feature.novel.state

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesDetail
import com.pixiv.api.model.Series
import com.pixiv.reader.core.common.ExportState
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.detail.state.NovelDirectory
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.core.network.novel.acceptsChapter
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.data.DownloadRepository
import com.pixiv.reader.core.network.novel.NovelDownloadLauncher
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.core.data.firstNovelCover
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 系列无独立封面，取首册 medium 并经 [SeriesRepository] 与用户主页系列列表共享缓存。
 * 关注态以 detail 内嵌 `is_followed` 初始 + getUserDetail 权威刷新；导出整系列/部分分册合并为单文件。
 */
@HiltViewModel
class NovelSeriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val context: Context,
    private val authors: UserRepository,
    private val series: SeriesRepository,
    filters: Flow<FeedFilter>,
    private val records: DownloadRepository,
    private val downloads: NovelDownloadLauncher,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    private val downloadOwner = authors.accountId
    private val requestGate = SeriesRequestGate(savedStateHandle.get<Long>("seriesId") ?: 0L)
    private val seriesId: Long get() = requestGate.seriesId

    private val _detail = MutableStateFlow<NovelSeriesDetail?>(null)
    val detail: StateFlow<NovelSeriesDetail?> = _detail.asStateFlow()

    /** 系列无独立封面，用首册 `image_urls` 兜底；null 表示无可用图。 */
    private val _firstNovelCover = MutableStateFlow<String?>(null)
    val firstNovelCover: StateFlow<String?> = _firstNovelCover.asStateFlow()

    val directory = NovelDirectory(viewModelScope, filters, series::allChapters)
    private val _target = MutableStateFlow(seriesId)
    val target = _target.asStateFlow()
    val paged = PagedState<Novel>(
        accepts = { directory.rules.value?.acceptsChapter(it) == true },
        keySelector = { it.id },
    )

    // ── 关注作者 / 追更（ToggleUiState 状态机） ────────────────────────────────

    private val _authorFollowState = MutableStateFlow(ToggleUiState.OFF)
    val authorFollowState: StateFlow<ToggleUiState> = _authorFollowState.asStateFlow()

    private val _watchlistState = MutableStateFlow(ToggleUiState.OFF)
    val watchlistState: StateFlow<ToggleUiState> = _watchlistState.asStateFlow()

    // ── 下载 / 导出 ──────────────────────────────────────────────────────────

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    private var exportObserverJob: Job? = null
    private var detailLoadJob: Job? = null
    private var authorFollowJob: Job? = null

    init {
        observeToggle(detail.map { it?.user?.id }, favoriteActions.followStates, _authorFollowState)
        observeToggle(detail.map { it?.id }, favoriteActions.novelWatchlist, _watchlistState)
        directory.reset(seriesId)
        viewModelScope.launch {
            directory.rules.filterNotNull().collect {
                if (seriesId <= 0L) return@collect
                _firstNovelCover.value = null
                paged.reset()
                load()
            }
        }
    }

    /** pane 场景切换加载目标；同 id 且已有详情时不重载（重组 / 重复点击不触发多余请求）。 */
    fun switchTo(id: Long) {
        if (id == seriesId && _detail.value != null) return
        requestGate.switchTo(id)
        detailLoadJob?.cancel()
        authorFollowJob?.cancel()
        directory.reset(id)
        exportObserverJob?.cancel()

        // 分页游标也要重置，否则旧系列数据串页
        _detail.value = null
        _firstNovelCover.value = null
        _authorFollowState.value = ToggleUiState.OFF
        _watchlistState.value = ToggleUiState.OFF
        _exportState.value = ExportState.Idle
        paged.reset()
        _target.value = id
        if (directory.rules.value != null) load()
    }

    fun load() {
        val request = requestGate.currentToken()
        detailLoadJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            paged.loadInitial(
                fetch = {
                    val resp = series.novel(request.seriesId)
                    if (requestGate.isCurrent(request)) {
                        _detail.value = resp.novel_series_detail
                        _watchlistState.value = favoriteActions.novelWatchlist.value[request.seriesId]
                            ?: ToggleUiState.from(resp.novel_series_detail?.watchlist_added == true)
                        directory.rememberFirstPage(request.seriesId, resp)
                        val first = resp.novel_series_first_novel ?: resp.items.firstOrNull()
                        _firstNovelCover.value = if (first != null && directory.rules.value?.acceptsChapter(first) == true) {
                            resp.firstNovelCover
                        } else null
                        resp.novel_series_detail?.user?.let { user ->
                            _authorFollowState.value = favoriteActions.followStates.value[user.id]
                                ?: ToggleUiState.from(user.is_followed == true)
                            loadAuthorFollowState(user.id, request)
                        }
                    }
                    resp
                },
                fetchNext = { cursor -> series.novel(request.seriesId, cursor) },
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)

    private fun loadAuthorFollowState(userId: Long, request: SeriesRequestToken) {
        authorFollowJob?.cancel()
        authorFollowJob = viewModelScope.launch {
            try {
                val connected = favoriteActions.connectionCheck()
                val followed = authors.followed(userId) ?: return@launch
                if (!requestGate.isCurrent(request) || !connected()) return@launch
                _authorFollowState.value = favoriteActions.setUserFollowState(userId, followed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // best-effort：失败保留内嵌值。
            }
        }
    }

    fun toggleFollowAuthor() {
        val request = requestGate.currentToken()
        val userId = _detail.value?.user?.id ?: return
        runToggle(
            _authorFollowState,
            CoreR.string.core_msg_followed_author,
            CoreR.string.core_msg_unfollowed,
            isCurrent = { requestGate.isCurrent(request) },
        ) { favoriteActions.toggleFollowUser(userId, it) }
    }

    fun toggleWatchlist() {
        val request = requestGate.currentToken()
        runToggle(
            _watchlistState,
            CoreR.string.core_msg_watching_added,
            CoreR.string.core_msg_watching_removed,
            isCurrent = { requestGate.isCurrent(request) },
        ) { favoriteActions.toggleNovelWatchlist(request.seriesId, it) }
    }

    /** 先写好待同步索引并唯一入队 WorkManager，再按精确复合主键等待终态。 */
    fun export(format: NovelExportFormat, selected: SeriesSelection<Novel>) {
        if (_exportState.value.isRunning) return
        val requestToken = requestGate.currentToken()
        val targetSeriesId = requestToken.seriesId
        val first = directory.anchorFor(selected) ?: return
        val anchor = first.copy(series = Series(targetSeriesId, _detail.value?.title ?: first.series?.title))
        val chapterIds = if (selected.whole) emptyList() else selected.chapters.map(Novel::id)
        _exportState.value = ExportState.Running(context.getString(R.string.novel_msg_export_queued))
        exportObserverJob?.cancel()
        exportObserverJob = viewModelScope.launch {
            try {
                val key = downloads.enqueue(anchor, targetSeriesId, chapterIds, format.name, downloadOwner)
                if (key == null) {
                    if (requestGate.isCurrent(requestToken)) trySendMessage(UiMessage(CoreR.string.core_msg_batch_selected_all_done))
                    return@launch
                }
                if (!requestGate.isCurrent(requestToken)) return@launch
                trySendMessage(UiMessage(R.string.novel_msg_export_queued))
                records.awaitNovelExport(anchor.id, format.name, key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestGate.isCurrent(requestToken)) {
                    trySendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty())))
                }
            } finally {
                if (requestGate.isCurrent(requestToken)) _exportState.value = ExportState.Idle
            }
        }
    }
}
