package com.pixiv.reader.feature.user.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class UserFollowingViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : ViewModel() {

    private val userId: Long = savedStateHandle.get<Long>("userId") ?: 0L
    val isSelf: Boolean = userId > 0L && userId == pixivRepository.pixivApi.session.loggedInUid

    private val _restrict = MutableStateFlow("public")
    val restrict: StateFlow<String> = _restrict.asStateFlow()

    val paged = PagedState<UserPreview>(keySelector = { it.user?.id })

    init {
        load()
    }

    fun selectRestrict(restrict: String) {
        if (!isSelf || _restrict.value == restrict) return
        _restrict.value = restrict
        paged.reset()
        load()
    }

    fun load() {
        val restrict = _restrict.value
        viewModelScope.launch {
            paged.loadInitial(
                fetch = { pixivRepository.api.getFollowingUsers(userId, restrict) },
                fetchNext = { pixivRepository.api.getNextUsers(it) },
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
}
