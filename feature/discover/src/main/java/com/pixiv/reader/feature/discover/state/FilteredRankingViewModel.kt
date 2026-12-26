package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.artworkRanking
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.core.ranking.state.ArtworkRankingViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

abstract class FilteredRankingViewModel(
    pixivRepository: PixivRepository,
    favoriteActions: FavoriteActions,
    modes: List<RankingModeInfo>,
    board: RankingBoard,
) : ArtworkRankingViewModel(
    modes, board,
    fetch = { query, cursor -> pixivRepository.request { artworkRanking(query, cursor) } },
    favorite = { id, value -> favoriteActions.toggleIllustFavorite(id, value) },
)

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
