package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.network.feed.userEntries
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.network.favorite.bookmarkTagNames
import com.pixiv.reader.core.interaction.BatchOperation
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@HiltViewModel
class BookmarkViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
    private val illustDownloadEnqueuer: IllustDownloadEnqueuer,
) : MessageViewModel() {

    private val uid: Long = pixivRepository.pixivApi.session.loggedInUid

    val scope get() = viewModelScope
    val batch = WorkBatch(viewModelScope, favoriteActions::interactionVersion)
    val collection = BookmarkCollection(
        initial = BookmarkQuery(
            type = if (savedStateHandle.get<String>("type") == "novel") BookmarkType.NOVEL else BookmarkType.ILLUST,
            tag = savedStateHandle["tag"],
        ),
        work = UserEntry::work,
        version = favoriteActions::interactionVersion,
        fetch = { query, cursor ->
            val list = if (query.novel) UserList.BOOKMARK_NOVELS else UserList.BOOKMARKS
            val request = UserListRequest(list, uid, uid, query.privateOnly, query.tag)
            pixivRepository.request { userEntries(request, cursor, ::UserEntry) }
        },
        save = { row, enabled, draft ->
            favoriteActions.setBookmark(
                row.work.isNovel, row.work.id, enabled, draft, previous = row.work.bookmarked,
            ).getOrThrow()
        },
    )

    suspend fun tagsFor(novel: Boolean, privateOnly: Boolean): List<String> {
        val current = favoriteActions.connectionCheck()
        val tags = pixivRepository.request.bookmarkTagNames(uid, novel, privateOnly)
        if (!current()) throw CancellationException("Session changed")
        return tags
    }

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
