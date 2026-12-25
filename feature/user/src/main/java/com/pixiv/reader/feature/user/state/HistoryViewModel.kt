package com.pixiv.reader.feature.user.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.network.favorite.FavoriteActions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val browseHistoryDao: BrowseHistoryDao,
    local: LocalActions,
    favoriteActions: FavoriteActions,
    storedBookmarks: StoredCardBookmarks,
) : StoredCardsViewModel(local, favoriteActions, storedBookmarks) {

    private val history = TypedItems(viewModelScope) { type -> browseHistoryDao.observeByType(type, 200) }

    fun historyFor(filter: HistoryFilter): StateFlow<List<BrowseHistoryEntity>> =
        history.forType(filter.targetType)

    fun clearByType(filter: HistoryFilter) {
        clearStored(filter.targetType, later = false) {
            val snapshot = browseHistoryDao.takeByType(filter.targetType)
            if (snapshot.isEmpty()) null else LocalResult(snapshot.size) { browseHistoryDao.restoreRemoved(snapshot) }
        }
    }

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
}
