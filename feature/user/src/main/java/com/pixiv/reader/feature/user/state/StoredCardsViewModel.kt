package com.pixiv.reader.feature.user.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.interaction.removal
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import kotlinx.coroutines.launch

@HiltViewModel
class StoredCardsViewModel @Inject constructor(
    historyDao: BrowseHistoryDao,
    laterDao: ReadLaterDao,
    local: LocalActions,
    private val favoriteActions: FavoriteActions,
    private val storedBookmarks: StoredCardBookmarks,
) : MessageViewModel() {
    val history = StoredItems(
        viewModelScope, false, local, libraryEdits, StoredPayload::id,
        observe = { type ->
            historyDao.observeByType(type, 200).map { rows ->
                rows.map { StoredPayload(it.targetId, it.title, it.coverUrl, it.payloadJson) }
            }
        },
        take = { type -> historyDao.takeByType(type).removal(historyDao::restoreRemoved) },
    )
    val later = StoredItems(
        viewModelScope, true, local, libraryEdits, StoredPayload::id,
        observe = { type ->
            laterDao.observeByType(type).map { rows ->
                rows.map { StoredPayload(it.targetId, it.title, it.coverUrl, it.payloadJson) }
            }
        },
        take = { type -> laterDao.takeByType(type).removal(laterDao::restoreRemoved) },
    )

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)

    fun bookmarkFromUnknown(type: String, id: Long) = libraryEdits.launch {
        storedBookmarks.bookmarkIfAbsent(type, id).getOrThrow()
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)
}
