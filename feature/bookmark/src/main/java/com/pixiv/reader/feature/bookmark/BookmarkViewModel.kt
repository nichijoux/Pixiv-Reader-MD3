package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.BatchOperation
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class BookmarkViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    pixivRepository: PixivRepository,
    favoriteActions: FavoriteActions,
    private val illustDownloadEnqueuer: IllustDownloadEnqueuer,
) : MessageViewModel() {

    val scope get() = viewModelScope
    val batch = WorkBatch(viewModelScope, favoriteActions::interactionVersion)
    val collection = BookmarkCollection(
        initial = BookmarkQuery(
            type = if (savedStateHandle.get<String>("type") == "novel") BookmarkType.NOVEL else BookmarkType.ILLUST,
            tag = savedStateHandle["tag"],
        ),
        base = Query(Feed.BOOKMARKS, id = pixivRepository.pixivApi.session.loggedInUid),
        catalog = pixivRepository.catalog, relations = favoriteActions,
    )

    fun removed(undo: () -> Unit) {
        trySendMessage(UiMessage(
            CoreR.string.core_msg_unbookmarked, type = MessageType.INFO,
            actionRes = CoreR.string.core_action_undo, onAction = undo,
        ))
    }

    fun failed(error: Throwable) {
        trySendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
    }

    fun download(items: List<UserEntry>, ids: Set<Long>) {
        viewModelScope.launch {
            illustDownloadEnqueuer.enqueueSelection(items.mapNotNull(UserEntry::image), ids)?.let { sendMessage(it) }
        }
    }

    suspend fun report(action: BatchOperation, result: BatchResult<Long>) {
        if (result.succeeded.isNotEmpty()) {
            val message = if (action == BatchOperation.REMOVE) R.string.bookmark_batch_removed else R.string.bookmark_batch_updated
            sendMessage(UiMessage(message, listOf(result.succeeded.size), MessageType.SUCCESS))
        }
        if (result.failed.isNotEmpty()) sendMessage(UiMessage(R.string.bookmark_batch_failed, type = MessageType.ERROR))
    }
}
