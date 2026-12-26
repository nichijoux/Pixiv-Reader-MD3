package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.network.feed.artworkRanking
import com.pixiv.reader.core.ranking.state.ArtworkRankingViewModel
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * 插画榜 7 段（日/周/月/男性向/女性向/新人/R18）。插画专属 mode：day / day_male / day_female；
 * 周/月/新人/R18 为通用 mode。
 */
@HiltViewModel
class IllustRankingViewModel @Inject constructor(
    pixivRepository: PixivRepository,
    favoriteActions: FavoriteActions,
) : ArtworkRankingViewModel(
    fetch = { query, cursor -> pixivRepository.request { artworkRanking(query, cursor) } },
    favorite = { id, value -> favoriteActions.toggleIllustFavorite(id, value) },
    modes = ILLUST_MODES,
    board = RankingBoard.ILLUST,
)
