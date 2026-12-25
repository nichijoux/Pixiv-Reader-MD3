package com.pixiv.reader.feature.user.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.network.favorite.FavoriteActions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** 加入 / 移出的主入口在卡片长按菜单，本页提供按分类筛选、快捷收藏与可撤销清空。 */
@HiltViewModel
class ReadLaterViewModel @Inject constructor(
    private val readLaterDao: ReadLaterDao,
    local: LocalActions,
    favoriteActions: FavoriteActions,
    storedBookmarks: StoredCardBookmarks,
) : StoredCardsViewModel(local, favoriteActions, storedBookmarks) {

    private val items = TypedItems(viewModelScope, readLaterDao::observeByType)

    fun itemsFor(type: String): StateFlow<List<ReadLaterEntity>> = items.forType(type)

    fun clearByType(type: String) {
        clearStored(type, later = true) {
            val snapshot = readLaterDao.takeByType(type)
            if (snapshot.isEmpty()) null else LocalResult(snapshot.size) { readLaterDao.restoreRemoved(snapshot) }
        }
    }
}
