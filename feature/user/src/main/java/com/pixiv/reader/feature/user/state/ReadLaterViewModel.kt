package com.pixiv.reader.feature.user.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 加入 / 移出的主入口在卡片长按菜单，本页提供按分类筛选、快捷收藏与可撤销清空。 */
@HiltViewModel
class ReadLaterViewModel @Inject constructor(
    private val readLaterDao: ReadLaterDao,
    private val favoriteActions: FavoriteActions,
    private val storedBookmarks: StoredCardBookmarks,
) : MessageViewModel() {

    private val items = TypedItems(viewModelScope, readLaterDao::observeByType)

    fun itemsFor(type: String): StateFlow<List<ReadLaterEntity>> = items.forType(type)

    fun clearByType(type: String) {
        viewModelScope.launch {
            val snapshot = runCatching { readLaterDao.getByType(type) }.getOrDefault(emptyList())
            if (snapshot.isEmpty()) return@launch
            readLaterDao.clearByType(type)
            sendMessage(
                UiMessage(
                    res = R.string.read_later_cleared_count,
                    args = listOf(snapshot.size),
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = { viewModelScope.launch { runCatching { readLaterDao.upsertAll(snapshot) } } },
                ),
            )
        }
    }

    fun bookmarkFromUnknown(type: String, id: Long) {
        viewModelScope.launch {
            storedBookmarks.bookmarkIfAbsent(type, id).onFailure {
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(it.message.orEmpty()), MessageType.ERROR))
            }
        }
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)
}
