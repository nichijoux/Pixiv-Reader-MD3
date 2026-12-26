package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.network.model.watchWork
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    val controls = relationControls(favoriteActions)
}
