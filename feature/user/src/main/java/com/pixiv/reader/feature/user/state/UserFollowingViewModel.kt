package com.pixiv.reader.feature.user.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.network.feed.userPeople
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class UserFollowingViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : UserRestrictedPagedViewModel<UserPreview>(savedStateHandle, pixivRepository, UserList.FOLLOWING, keySelector = { it.user?.id }) {

    init {
        load()
    }

    override suspend fun fetchPage(request: UserListRequest, cursor: String?) =
        pixivRepository.api.userPeople(request, cursor)

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
}
