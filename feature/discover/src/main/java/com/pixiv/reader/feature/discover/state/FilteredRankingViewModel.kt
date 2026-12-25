package com.pixiv.reader.feature.discover.state

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.artworkRanking
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.core.ranking.state.RankingPagedViewModel
import com.pixiv.reader.core.ui.state.PagedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

open class FilteredRankingViewModel(
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
    modes: List<RankingModeInfo>,
    board: RankingBoard,
) : RankingPagedViewModel<Illust>(modes, board, accepts = { it.id > 0L }, keySelector = { it.id }) {

    override suspend fun loadInitialFor(paged: PagedState<Illust>, query: RankingQuery) {
        paged.loadInitial(
            fetch = { pixivRepository.api.artworkRanking(query) },
            fetchNext = { pixivRepository.api.artworkRanking(query, it) },
        )
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        toggleFavoriteNotified(
            nowFavorite,
            CoreR.string.core_msg_bookmarked,
            CoreR.string.core_msg_unbookmarked,
            CoreR.string.core_msg_action_failed,
        ) { favoriteActions.toggleIllustFavorite(illustId, it) }
}

@HiltViewModel
class PeriodRankingViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    favoriteActions: FavoriteActions,
) : FilteredRankingViewModel(pixivRepository, favoriteActions, PERIOD_MODES, RankingBoard.ERA)

@HiltViewModel
class WallpaperRankingViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    favoriteActions: FavoriteActions,
) : FilteredRankingViewModel(pixivRepository, favoriteActions, PERIOD_MODES, RankingBoard.WALLPAPER)

@HiltViewModel
class AiRankingViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    favoriteActions: FavoriteActions,
) : FilteredRankingViewModel(pixivRepository, favoriteActions, AI_MODES, RankingBoard.AI)
