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
import com.pixiv.reader.core.network.novel.submitExport
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.detail.state.NovelDirectory
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.core.network.novel.acceptsChapter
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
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
    val controls = relationControls(favoriteActions)
    private var authorFollowJob: Job? = null

    val session = SeriesSession(
        viewModelScope, savedStateHandle.get<Long>("seriesId") ?: 0L, novel = true,
        idOf = Novel::id, accepts = FeedFilter::acceptsChapter,
        cover = { it.image_urls?.medium ?: it.image_urls?.squareCover() },
        directory = directory.chapters,
        bind = { work, token ->
            authorFollowJob?.cancel()
            val author = work?.creator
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
                favoriteActions.setUserFollowState(userId, followed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // best-effort：失败保留内嵌值。
            }
        }
    }

    fun export(format: NovelExportFormat, selected: SeriesSelection<Novel>) {
        val requestToken = requestGate.currentToken()
        val targetSeriesId = requestToken.seriesId
        val first = directory.anchorFor(selected) ?: return
        val anchor = first.copy(series = Series(targetSeriesId, session.detail.value?.title ?: first.series?.title))
        val exports = exportState.value.forSelection(null, targetSeriesId)
        viewModelScope.launch {
            val message = downloads.submitExport(
                anchor, selected, format.name, downloadOwner, exports, R.string.novel_msg_export_queued,
            )
            if (message != null && requestGate.isCurrent(requestToken)) trySendMessage(message)
        }
    }
}
