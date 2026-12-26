package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.common.model.SeriesSession
import com.pixiv.reader.core.common.model.SeriesBatch
import com.pixiv.reader.core.network.model.seriesWork
import com.pixiv.reader.core.ui.component.actions.accepts
import kotlinx.coroutines.flow.flowOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

@HiltViewModel
class MangaSeriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val series: SeriesRepository,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    private val seriesId = savedStateHandle.get<Long>("seriesId") ?: 0L
    private val _watchlistState = MutableStateFlow(ToggleUiState.OFF)
    val watchlistState = _watchlistState.asStateFlow()

    val session = SeriesSession(
        viewModelScope, seriesId, novel = false, idOf = Illust::id,
        accepts = { rules, item -> rules.content.accepts(item) },
        cover = { it.image_urls?.let { urls -> urls.medium ?: urls.square_medium } },
        bind = { detail, _ ->
            _watchlistState.value = favoriteActions.mangaWatchlist.value[seriesId]
                ?: ToggleUiState.from(detail?.bookmarked == true)
        },
    ) { id, cursor ->
        val page = series.manga(id, cursor)
        SeriesBatch(page.illust_series_detail?.seriesWork(id, novel = false), page.items, page.next_url)
    }

    init {
        observeToggle(flowOf(seriesId), favoriteActions.mangaWatchlist, _watchlistState)
    }

    fun toggleWatchlist() {
        runToggle(
            _watchlistState,
            CoreR.string.core_msg_watching_added,
            CoreR.string.core_msg_watching_removed,
        ) { favoriteActions.toggleMangaWatchlist(seriesId, it) }
    }
}
