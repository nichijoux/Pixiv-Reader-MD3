package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.network.feed.rankingEntries
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.ranking.state.RankingPagedViewModel
import com.pixiv.reader.core.ranking.ui.workModes
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel

@HiltViewModel(assistedFactory = ArtworkRankingViewModel.Factory::class)
class ArtworkRankingViewModel @AssistedInject constructor(
    @Assisted board: RankingBoard,
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : RankingPagedViewModel<UserEntry>(board.workModes, board, keySelector = { it.work.id }) {
    @AssistedFactory
    interface Factory {
        fun create(board: RankingBoard): ArtworkRankingViewModel
    }

    override suspend fun fetch(query: RankingQuery, cursor: String?) =
        pixivRepository.request { rankingEntries(query, cursor, ::UserEntry) }

    fun toggleIllustFavorite(id: Long, enabled: Boolean) =
        toggleFavoriteNotified(enabled) { favoriteActions.toggleIllustFavorite(id, it) }
}
