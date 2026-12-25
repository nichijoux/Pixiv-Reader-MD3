package com.pixiv.reader.feature.user.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.feature.user.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

abstract class StoredCardsViewModel(
    private val local: LocalActions,
    protected val favoriteActions: FavoriteActions,
    private val storedBookmarks: StoredCardBookmarks,
) : MessageViewModel() {
    protected fun clearStored(type: String, later: Boolean, take: suspend () -> LocalResult?) {
        runLocal {
            val removed = local.clearStored(type, later, take) ?: return@runLocal
            sendMessage(
                UiMessage(
                    res = if (later) R.string.read_later_cleared_count else R.string.history_cleared_count,
                    args = listOf(removed.count),
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = { runLocal(removed.undo) },
                ),
            )
        }
    }

    private fun runLocal(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(failure.message.orEmpty()), MessageType.ERROR))
            }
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
