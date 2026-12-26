package com.pixiv.reader.core.detail.state

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.common.model.UserPages
import com.pixiv.reader.core.network.feed.userEntries
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class UserListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : ViewModel() {

    val pages = UserPages(
        viewModelScope, savedStateHandle.get<Long>("userId") ?: savedStateHandle.get<Long>("illustId") ?: 0L,
        pixivRepository.pixivApi.session.loggedInUid, UserEntry::work,
        fetch = { request, cursor -> pixivRepository.request { userEntries(request, cursor, ::UserEntry) } },
    )

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
}
