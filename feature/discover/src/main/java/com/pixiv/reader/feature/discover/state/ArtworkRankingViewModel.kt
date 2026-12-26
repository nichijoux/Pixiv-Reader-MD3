package com.pixiv.reader.feature.discover.state

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.ranking.state.RankingPagedViewModel
import com.pixiv.reader.core.ranking.ui.workModes
import com.pixiv.reader.core.ui.state.PagedState
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.artworkRanking
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel

@HiltViewModel(assistedFactory = ArtworkRankingViewModel.Factory::class)
class ArtworkRankingViewModel @AssistedInject constructor(
    @Assisted board: RankingBoard,
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : RankingPagedViewModel<Illust>(board.workModes, board, accepts = { it.id > 0L }, keySelector = Illust::id) {
    @AssistedFactory
    interface Factory {
        fun create(board: RankingBoard): ArtworkRankingViewModel
    }

    override suspend fun loadInitialFor(paged: PagedState<Illust>, query: RankingQuery) =
        paged.loadInitial(
            { pixivRepository.request { artworkRanking(query) } },
            { cursor -> pixivRepository.request { artworkRanking(query, cursor) } },
        )

    fun toggleIllustFavorite(id: Long, enabled: Boolean) =
        toggleFavoriteNotified(enabled) { favoriteActions.toggleIllustFavorite(id, it) }
}
