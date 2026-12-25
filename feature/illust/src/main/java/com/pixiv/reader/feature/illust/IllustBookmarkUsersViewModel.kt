package com.pixiv.reader.feature.illust

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.network.feed.userPeople
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class IllustBookmarkUsersViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : ViewModel() {

    private val illustId: Long = savedStateHandle.get<Long>("illustId") ?: 0L

    val paged = PagedState<UserPreview>(keySelector = { it.user?.id })

    init {
        if (illustId > 0L) load()
    }

    fun load() {
        viewModelScope.launch {
            if (!paged.needsInitialLoad()) return@launch
            val request = UserListRequest(UserList.BOOKMARK_USERS, illustId, pixivRepository.pixivApi.session.loggedInUid)
            paged.loadInitial(
                fetch = { pixivRepository.api.userPeople(request) },
                fetchNext = { pixivRepository.api.userPeople(request, it) },
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
}
