package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.common.model.SeriesSession
import com.pixiv.reader.core.common.model.SeriesBatch
import com.pixiv.reader.core.network.model.seriesWork
import com.pixiv.reader.core.ui.component.actions.accepts
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MangaSeriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val series: SeriesRepository,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    private val seriesId = savedStateHandle.get<Long>("seriesId") ?: 0L
    val controls = relationControls(favoriteActions)

    val session = SeriesSession(
        viewModelScope, seriesId, novel = false, idOf = Illust::id,
        accepts = { rules, item -> rules.content.accepts(item) },
        cover = { it.image_urls?.let { urls -> urls.medium ?: urls.square_medium } },
    ) { id, cursor ->
        val page = series.manga(id, cursor)
        SeriesBatch(page.illust_series_detail?.seriesWork(id, novel = false), page.items, page.next_url)
    }
}
