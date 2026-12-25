package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.interaction.CommentThread
import com.pixiv.reader.core.interaction.CommentSlice
import com.pixiv.reader.core.interaction.CommentComposer
import kotlinx.coroutines.isActive
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import com.pixiv.reader.core.comment.ui.CommentListContent
import com.pixiv.reader.core.comment.ui.CommentPage
import com.pixiv.reader.core.comment.ui.DesktopCommentFields
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CommentPane(work: Work, inline: Boolean, onClose: () -> Unit) = key(work.key) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val session by app.accounts.state.collectAsState()
    val uid = session.active?.uid ?: 0
    val readOnly = (!work.isImage && !work.isNovel) || uid <= 0L
    val scope = rememberCoroutineScope()
    val thread = remember(app) { CommentThread(scope, DesktopCommentFields, app::interactionVersion) }
    val composer = remember(app) { CommentComposer(work.key, DesktopCommentFields, app.commentDrafts) }
    val page by thread.page.collectAsState()
    val content by thread.content.collectAsState()
    val sort by thread.order.collectAsState()
    val loading by thread.repliesLoading.collectAsState()
    val failed by thread.repliesFailed.collectAsState()
    val expanded by thread.expandedReplies.collectAsState()
    val showHidden by thread.showFiltered.collectAsState()
    val address by composer.target.collectAsState()
    val draft by composer.draft.collectAsState(composer.currentText)
    var stickers by remember { mutableStateOf(emptyList<Sticker>()) }
    LaunchedEffect(uid, prefs.blockedUsers, prefs.spamFilter, prefs.commentFilterRules) {
        thread.filter(uid, prefs.blockedUsers, prefs.spamFilter, prefs.commentFilterRules)
    }
    suspend fun load() {
        thread.reload { cursor, parent ->
            val result = app.catalog.comments(work, cursor, parent)
            CommentSlice(result.items, result.cursor)
        }
    }
    fun post(stamp: Long?) {
        if (readOnly) return
        val submitted = composer.target.value
        app.postComment(work, submitted.parent ?: 0L, stamp) { consumed ->
            if (scope.isActive) {
                composer.published(submitted, consumed)
                thread.published(submitted.root)
            }
        }
    }
    LaunchedEffect(thread, session.connectionVersion) { load() }
    LaunchedEffect(readOnly, session.connectionVersion) {
        if (!readOnly) {
            try {
                stickers = app.catalog.stickers()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // 贴纸目录不可用时仍可以发送文字和表情。
            }
        }
    }
    CommentPage(sort, thread::toggleSort, onClose, count = content.items.size.takeUnless { inline }) { modifier ->
        DesktopCommentFields.CommentListContent(
            comments = content.items,
            rawCommentCount = content.rawCount,
            isLoading = page.loading,
            isLoadingMore = page.loadingMore,
            hasMore = page.cursor != null,
            sortOrder = sort,
            error = if (page.error != null) stringResource(Res.string.core_comment_failed) else null,
            replies = content.replies,
            repliesLoading = loading,
            repliesFailed = failed,
            expandedReplies = expanded,
            draft = draft,
            replyTarget = address.reply,
            stamps = stickers,
            emptyText = stringResource(Res.string.core_comment_empty),
            onLoadComments = { scope.launch { load() } },
            onLoadMoreComments = { scope.launch { thread.loadMore() } },
            onOpenUser = { id ->
                if (id > 0) app.navigate(Destination.Detail(Work(id, Kind.USER, "", Creator(id, ""))))
            },
            onReply = composer::replyTo,
            onLoadReplies = thread::loadReplies,
            onRetryReplies = thread::retryReplies,
            onToggleRepliesExpanded = thread::toggleReplies,
            onDraftChange = composer::edit,
            onPost = { post(null) },
            onStampPick = ::post,
            ownUid = uid,
            onDeleteComment = if (readOnly) null else { id ->
                app.runTask(Res.string.core_comment_delete_failed) {
                    val removed = thread.delete(id, uid, readOnly) { app.catalog.deleteComment(id, work.isNovel) }
                    if (removed && scope.isActive) app.message(Res.string.core_comment_deleted)
                }
            },
            filteredCount = content.hidden,
            showFilteredComments = showHidden,
            onToggleShowFiltered = thread::toggleShowFiltered,
            readOnly = readOnly,
            modifier = modifier,
        )
    }
}
