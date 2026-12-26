package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.network.session.PixivRepository
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class WatchlistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    client: PixivRepository,
    seriesRepository: SeriesRepository,
    favoriteActions: FavoriteActions,
) : MessageViewModel() {

    val session = WatchlistSession(
        viewModelScope, WatchlistSegment.parse(savedStateHandle.get<String>("type")),
        fetch = client.catalog::watchlist,
        overrides = { favoriteActions.watchlist(it).states }, resetUndo = favoriteActions::resetWatchUndo,
        enrich = { ids, target, novel, refresh -> seriesRepository.fillSeries(ids, target, novel, 4, refresh) },
    )

    val controls = relationControls(favoriteActions)
}
