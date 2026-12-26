package com.pixiv.reader.core.comment.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import com.pixiv.reader.core.interaction.CommentSession
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun <C : Any, S : Any> CommentFields<C, S>.CommentScreen(
    session: CommentSession<C, S>,
    ownUid: Long,
    inline: Boolean,
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    submit: (Long?, Long?, (Boolean) -> Unit) -> Unit,
    onDelete: (Long) -> Unit,
    readOnly: Boolean = ownUid <= 0L,
    errorLabel: String? = null,
) {
    val thread = session.thread
    val composer = session.composer
    val page by thread.page.collectAsState()
    val content by thread.content.collectAsState()
    val sort by thread.order.collectAsState()
    val address by composer.target.collectAsState()
    key(session, address.work) {
        CommentPage(sort, thread::toggleSort, onBack, count = content.items.size.takeUnless { inline }) { modifier ->
            CommentListContent(
                comments = content.items, rawCommentCount = content.rawCount,
                isLoading = page.loading, isLoadingMore = page.loadingMore, hasMore = page.cursor != null,
                sortOrder = sort, error = page.error?.let { errorLabel ?: it },
                replies = content.replies, repliesLoading = thread.repliesLoading.collectAsState().value,
                repliesFailed = thread.repliesFailed.collectAsState().value,
                expandedReplies = thread.expandedReplies.collectAsState().value,
                draft = composer.draft.collectAsState(composer.currentText).value,
                replyTarget = address.reply, stamps = session.stamps.collectAsState().value,
                emptyText = stringResource(Res.string.core_comment_empty),
                onLoadComments = session::reload, onLoadMoreComments = session::loadMore,
                onOpenUser = onOpenUser, onReply = composer::replyTo,
                onLoadReplies = thread::loadReplies, onRetryReplies = thread::retryReplies,
                onToggleRepliesExpanded = thread::toggleReplies,
                onDraftChange = composer::edit,
                onPost = { if (!readOnly) session.post(null, submit) },
                onStampPick = { if (!readOnly) session.post(it, submit) },
                ownUid = ownUid, onDeleteComment = onDelete.takeUnless { readOnly },
                filteredCount = content.hidden, showFilteredComments = thread.showFiltered.collectAsState().value,
                onToggleShowFiltered = thread::toggleShowFiltered,
                translations = session.translations.collectAsState().value,
                translatingIds = session.translating.collectAsState().value,
                onTranslateComment = if (readOnly) null else session::translate,
                readOnly = readOnly, modifier = modifier,
            )
        }
    }
}
