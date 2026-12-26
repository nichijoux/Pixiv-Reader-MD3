package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.network.feed.artworkRanking
import com.pixiv.reader.core.ranking.state.ArtworkRankingViewModel
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * 漫画榜 5 段（日/周/月/新人/R18）。周/月/新人/R18 为通用 mode，可能混入插画；
 * pixiv 漫画专属榜仅有 `day_manga`，改这组 mode 前需确认服务端行为。
 */
@HiltViewModel
class MangaRankingViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    favoriteActions: FavoriteActions,
) : ArtworkRankingViewModel(
    fetch = { query, cursor -> pixivRepository.request { artworkRanking(query, cursor) } },
    favorite = { id, value -> favoriteActions.toggleIllustFavorite(id, value) },
    modes = MANGA_MODES,
    board = RankingBoard.MANGA,
)
