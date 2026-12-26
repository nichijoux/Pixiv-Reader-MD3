package com.pixiv.reader.feature.discover.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.network.feed.creatorRanking
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.pageBatch
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class UserRankingViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : androidx.lifecycle.ViewModel() {

    private val query = RankingBoard.USERS.request()
    val users = FeedChannel(PageController<UserPreview>(keyOf = { it.user?.id })) {
        pixivRepository.request { creatorRanking(query, it) }.pageBatch()
    }

    fun toggleFollow(userId: Long, nowFollowed: Boolean) {
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
    }
}
