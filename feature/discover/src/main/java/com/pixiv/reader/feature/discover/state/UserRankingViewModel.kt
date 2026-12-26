package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.network.feed.UserEntry
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.favorite.FavoriteActions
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

    val users = FeedChannel(PageController<UserEntry>(keyOf = { it.work.id })) {
        pixivRepository.catalog.fetch(Query(Feed.USER_RANK), it).window()
    }

    fun toggleFollow(userId: Long, nowFollowed: Boolean) {
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
    }
}
