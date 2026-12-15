package com.pixiv.reader.feature.user.state

import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 历史类型筛选（作品 / 小说 / 用户；作品段涵盖插画/漫画/动图）。 */
enum class HistoryFilter(val targetType: String, @param:StringRes val labelRes: Int) {
    ILLUST("illust", R.string.history_filter_illust),
    NOVEL("novel", R.string.history_filter_novel),
    USER("user", R.string.history_filter_user),
}

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val browseHistoryDao: BrowseHistoryDao,
    private val favoriteActions: FavoriteActions,
    private val storedBookmarks: StoredCardBookmarks,
) : MessageViewModel() {

    private val history = TypedItems(viewModelScope) { type -> browseHistoryDao.observeByType(type, 200) }

    fun historyFor(filter: HistoryFilter): StateFlow<List<BrowseHistoryEntity>> =
        history.forType(filter.targetType)

    fun delete(entity: BrowseHistoryEntity) {
        viewModelScope.launch {
            browseHistoryDao.delete(entity)
            sendMessage(
                UiMessage(
                    res = R.string.history_item_removed,
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = { viewModelScope.launch { runCatching { browseHistoryDao.replaceTop(entity) } } },
                ),
            )
        }
    }

    fun clearByType(filter: HistoryFilter) {
        viewModelScope.launch {
            val snapshot = runCatching { browseHistoryDao.getByType(filter.targetType) }.getOrDefault(emptyList())
            if (snapshot.isEmpty()) return@launch
            browseHistoryDao.clearByType(filter.targetType)
            sendMessage(
                UiMessage(
                    res = R.string.history_cleared_count,
                    args = listOf(snapshot.size),
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = { viewModelScope.launch { runCatching { snapshot.asReversed().forEach { browseHistoryDao.replaceTop(it) } } } },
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

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)
}
