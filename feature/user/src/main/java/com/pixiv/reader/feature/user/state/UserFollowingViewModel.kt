package com.pixiv.reader.feature.user.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class UserFollowingViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : UserRestrictedPagedViewModel<UserPreview>(savedStateHandle, pixivRepository, keySelector = { it.user?.id }) {

    init {
        load()
    }

    override suspend fun fetchPage(restrict: String) = pixivRepository.api.getFollowingUsers(userId, restrict)
    override suspend fun fetchNextPage(nextUrl: String) = pixivRepository.api.getNextUsers(nextUrl)

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
}
