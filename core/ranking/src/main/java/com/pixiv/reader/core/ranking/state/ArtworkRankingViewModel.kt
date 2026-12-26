package com.pixiv.reader.core.ranking.state

import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.ui.state.PagedState

abstract class ArtworkRankingViewModel(
    modes: List<RankingModeInfo>,
    board: RankingBoard,
    private val fetch: suspend (RankingQuery, String?) -> Pageable<Illust>,
    private val favorite: suspend (Long, Boolean) -> Result<Unit>,
) : RankingPagedViewModel<Illust>(modes, board, accepts = { it.id > 0L }, keySelector = Illust::id) {

    override suspend fun loadInitialFor(paged: PagedState<Illust>, query: RankingQuery) =
        paged.loadInitial({ fetch(query, null) }, { fetch(query, it) })

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        toggleFavoriteNotified(
            nowFavorite,
            CoreR.string.core_msg_bookmarked,
            CoreR.string.core_msg_unbookmarked,
            CoreR.string.core_msg_action_failed,
        ) { favorite(illustId, it) }
}
