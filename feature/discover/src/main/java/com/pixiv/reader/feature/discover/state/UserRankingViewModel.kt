package com.pixiv.reader.feature.discover.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.network.feed.creatorRanking
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class UserRankingViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
) : androidx.lifecycle.ViewModel() {

    val paged = PagedState<UserPreview>(keySelector = { it.user?.id })

    private val query = RankingBoard.USERS.request()

    fun load() {
        viewModelScope.launch {
            if (!paged.needsInitialLoad()) return@launch
            paged.loadInitial(
                fetch = { pixivRepository.api.creatorRanking(query) },
                fetchNext = { pixivRepository.api.creatorRanking(query, it) },
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }

    fun toggleFollow(userId: Long, nowFollowed: Boolean) {
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
    }
}
