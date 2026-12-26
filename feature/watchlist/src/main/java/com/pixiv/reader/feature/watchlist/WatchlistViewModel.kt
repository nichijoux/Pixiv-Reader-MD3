package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.network.model.watchWork
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.common.MessageType
import kotlinx.coroutines.CoroutineStart
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class WatchlistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val feeds: FeedRepository,
    private val seriesRepository: SeriesRepository,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    val session = WatchlistSession(
        viewModelScope, WatchlistSegment.parse(savedStateHandle.get<String>("type")),
        fetch = { novel, cursor ->
            val page = when {
                cursor != null -> feeds.nextWatchlist(novel, cursor)
                novel -> feeds.novelWatchlist()
                else -> feeds.mangaWatchlist()
            }
            PageBatch(page.items.map { it.watchWork(novel) }, page.nextPageUrl)
        },
        overrides = { if (it) favoriteActions.novelWatchlist else favoriteActions.mangaWatchlist },
        resetUndo = favoriteActions::resetWatchUndo,
    )

    private val covers = MutableStateFlow(emptyMap<Long, String>())
    val mangaCovers = covers.asStateFlow()
    private val summaries = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
    val novelInfos = summaries.asStateFlow()

    suspend fun enrich(ids: List<Long>, novel: Boolean) {
        if (novel) seriesRepository.loadNovelInfos(ids, summaries, concurrency = 4)
        else seriesRepository.loadMangaCovers(ids, covers)
    }

    fun removeWatchlist(series: Work) {
        val novel = series.novelSeries
        val toggle = if (novel) favoriteActions::toggleNovelWatchlist else favoriteActions::toggleMangaWatchlist
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            toggle(series.id, false)
                .onSuccess {
                    val current = favoriteActions.watchUndo(series.id, novel)
                    sendMessage(
                        UiMessage(
                            CoreR.string.core_msg_watching_removed,
                            type = MessageType.INFO,
                            actionRes = CoreR.string.core_action_undo,
                            onAction = {
                                viewModelScope.launch {
                                    if (current()) {
                                        toggle(series.id, true).onFailure { reportFailure(it) }
                                    }
                                }
                            },
                        ),
                    )
                }.onFailure { reportFailure(it) }
        }
    }

    private suspend fun reportFailure(error: Throwable) {
        sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
    }

}
