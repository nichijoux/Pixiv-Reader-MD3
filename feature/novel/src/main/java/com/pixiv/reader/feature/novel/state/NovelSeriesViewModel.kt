package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.common.model.SeriesSession
import com.pixiv.reader.core.common.model.SeriesRequestToken
import com.pixiv.reader.core.common.model.SeriesBatch
import com.pixiv.reader.core.network.model.seriesWork
import com.pixiv.reader.core.common.model.squareCover
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.api.model.Series
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.common.download.novelScopeKey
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
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class NovelSeriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authors: UserRepository,
    private val series: SeriesRepository,
    filters: Flow<FeedFilter>,
    records: DownloadRepository,
    private val downloads: NovelDownloadLauncher,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    private val downloadOwner = authors.accountId
    val directory = NovelDirectory(viewModelScope, filters, series::allChapters)
    private val _authorFollowState = MutableStateFlow(ToggleUiState.OFF)
    val authorFollowState = _authorFollowState.asStateFlow()
    private val _watchlistState = MutableStateFlow(ToggleUiState.OFF)
    val watchlistState = _watchlistState.asStateFlow()
    private var authorFollowJob: Job? = null

    val session = SeriesSession(
        viewModelScope, savedStateHandle.get<Long>("seriesId") ?: 0L, novel = true,
        idOf = Novel::id, accepts = FeedFilter::acceptsChapter,
        cover = { it.image_urls?.medium ?: it.image_urls?.squareCover() },
        directory = directory.chapters,
        bind = { work, token ->
            authorFollowJob?.cancel()
            _watchlistState.value = work?.let { favoriteActions.novelWatchlist.value[it.id] }
                ?: ToggleUiState.from(work?.bookmarked == true)
            val author = work?.creator
            _authorFollowState.value = author?.let { favoriteActions.followStates.value[it.id] }
                ?: ToggleUiState.from(author?.followed == true)
            if (author != null && author.id > 0L) loadAuthorFollowState(author.id, token)
        },
    ) { id, cursor ->
        val page = series.novel(id, cursor)
        SeriesBatch(
            page.novel_series_detail?.seriesWork(id, novel = true), page.items, page.next_url,
            page.novel_series_first_novel ?: page.items.firstOrNull(),
        )
    }

    private val requestGate get() = session.gate
    val exportState = records.exports(session.target.map { null to it })
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NovelExports())

    init {
        observeToggle(session.detail.map { it?.creator?.id }, favoriteActions.followStates, _authorFollowState)
        observeToggle(session.detail.map { it?.id }, favoriteActions.novelWatchlist, _watchlistState)
        viewModelScope.launch {
            directory.rules.filterNotNull().collect { session.select(session.target.value, it) }
        }
    }

    fun switchTo(id: Long) = session.select(id, directory.rules.value)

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
        val userId = session.detail.value?.creator?.id?.takeIf { it > 0 } ?: return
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

    fun export(format: NovelExportFormat, selected: SeriesSelection<Novel>) {
        val requestToken = requestGate.currentToken()
        val targetSeriesId = requestToken.seriesId
        val first = directory.anchorFor(selected) ?: return
        val anchor = first.copy(series = Series(targetSeriesId, session.detail.value?.title ?: first.series?.title))
        val chapterIds = if (selected.whole) emptyList() else selected.chapters.map(Novel::id)
        val range = if (selected.whole) "" else novelScopeKey(targetSeriesId, chapterIds)
        if (exportState.value.forSelection(null, targetSeriesId).status(format.name, range)?.active == true) return
        viewModelScope.launch {
            try {
                val key = downloads.enqueue(anchor, targetSeriesId, chapterIds, format.name, downloadOwner)
                if (key == null) {
                    if (requestGate.isCurrent(requestToken)) trySendMessage(UiMessage(CoreR.string.core_msg_batch_selected_all_done))
                    return@launch
                }
                if (!requestGate.isCurrent(requestToken)) return@launch
                trySendMessage(UiMessage(R.string.novel_msg_export_queued))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestGate.isCurrent(requestToken)) {
                    trySendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty())))
                }
            }
        }
    }
}
