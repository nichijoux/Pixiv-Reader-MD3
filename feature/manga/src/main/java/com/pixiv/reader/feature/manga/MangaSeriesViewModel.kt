package com.pixiv.reader.feature.manga

import kotlinx.coroutines.flow.flowOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.NovelSeriesDetail
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 漫画系列详情（`v1/illust/series`）：系列详情（复用 NovelSeriesDetail，含 watchlist_added）+ 系列内作品分页。
 */
@HiltViewModel
class MangaSeriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val series: SeriesRepository,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    /** 路由参数，固定。 */
    private val seriesId: Long = savedStateHandle.get<Long>("seriesId") ?: 0L

    private val _detail = MutableStateFlow<NovelSeriesDetail?>(null)
    val detail: StateFlow<NovelSeriesDetail?> = _detail.asStateFlow()

    /** PagedState 累积，触底加载。 */
    val paged = PagedState<Illust>(keySelector = { it.id })

    /** 由 detail.watchlist_added 初始化，[toggleWatchlist] 驱动转移。 */
    private val _watchlistState = MutableStateFlow(ToggleUiState.OFF)
    val watchlistState: StateFlow<ToggleUiState> = _watchlistState.asStateFlow()

    init {
        observeToggle(flowOf(seriesId), favoriteActions.mangaWatchlist, _watchlistState)
        if (seriesId > 0L) load()
    }

    fun load() {
        viewModelScope.launch {
            paged.loadInitial(
                fetch = {
                    series.manga(seriesId).also { resp ->
                        _detail.value = resp.illust_series_detail
                        _watchlistState.value = favoriteActions.mangaWatchlist.value[seriesId]
                            ?: ToggleUiState.from(resp.illust_series_detail?.watchlist_added == true)
                    }
                },
                fetchNext = { cursor -> series.manga(seriesId, cursor) },
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }

    fun toggleWatchlist() {
        runToggle(
            _watchlistState,
            CoreR.string.core_msg_watching_added,
            CoreR.string.core_msg_watching_removed,
        ) { favoriteActions.toggleMangaWatchlist(seriesId, it) }
    }
}
