package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.state.CommentSortOrder
import com.pixiv.reader.core.comment.R
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes

/**
 * 评论 pane（Master-Detail 右栏内嵌评论区，首页 / 作品页 / 小说页共用）。
 *
 * 复用 [CommentListViewModel]，但 core:ui 不依赖 hilt：VM 由调用方 `hiltViewModel()` 注入，并在进入评论区前
 * `switchTo(type, id)` 定位目标。返回键导航（评论 → 详情 → 列表）由外层 pane 的 BackHandler 负责，本组件只管内容。
 */
@Composable
fun CommentPane(
    commentVm: CommentListViewModel,
    onOpenUser: (Long) -> Unit,
    onBackToDetail: () -> Unit,
) {
    val comments by commentVm.sortedComments.collectAsStateWithLifecycle()
    val rawComments by commentVm.commentsPaged.items.collectAsStateWithLifecycle()
    val sortOrder by commentVm.sortOrder.collectAsStateWithLifecycle()
    val isLoading by commentVm.commentsPaged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by commentVm.commentsPaged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by commentVm.commentsPaged.hasMore.collectAsStateWithLifecycle()
    val error by commentVm.commentsPaged.error.collectAsStateWithLifecycle()
    val replies by commentVm.replies.collectAsStateWithLifecycle()
    val repliesLoading by commentVm.repliesLoading.collectAsStateWithLifecycle()
    val repliesFailed by commentVm.repliesFailed.collectAsStateWithLifecycle()
    val expandedReplies by commentVm.expandedReplies.collectAsStateWithLifecycle()
    val draft by commentVm.commentDraft.collectAsStateWithLifecycle()
    val replyTarget by commentVm.replyTarget.collectAsStateWithLifecycle()
    val stamps by commentVm.stamps.collectAsStateWithLifecycle()
    val filteredCount by commentVm.filteredCount.collectAsStateWithLifecycle()
    val showFilteredComments by commentVm.showFilteredComments.collectAsStateWithLifecycle()
    val translations by commentVm.translations.collectAsStateWithLifecycle()
    val translatingIds by commentVm.translatingIds.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        // 顶部返回条：切回详情
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onBackToDetail)
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Sizes.s20),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.core_comment_back_to_detail),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.weight(1f))
            // IconButton 自行消费点击，不会穿透到整行的返回点击
            IconButton(onClick = commentVm::toggleSortOrder) {
                Icon(
                    if (sortOrder == CommentSortOrder.NEWEST_FIRST) {
                        Icons.Filled.ArrowDownward
                    } else {
                        Icons.Filled.ArrowUpward
                    },
                    contentDescription = stringResource(
                        if (sortOrder == CommentSortOrder.NEWEST_FIRST) {
                            R.string.comment_sort_newest_first
                        } else {
                            R.string.comment_sort_oldest_first
                        }
                    ),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        CommentListContent(
            comments = comments,
            rawCommentCount = rawComments.size,
            isLoading = isLoading,
            isLoadingMore = isLoadingMore,
            hasMore = hasMore,
            sortOrder = sortOrder,
            error = error,
            replies = replies,
            repliesLoading = repliesLoading,
            repliesFailed = repliesFailed,
            expandedReplies = expandedReplies,
            draft = draft,
            replyTarget = replyTarget,
            stamps = stamps,
            emptyText = stringResource(R.string.core_comment_empty),
            onLoadComments = commentVm::loadComments,
            onLoadMoreComments = commentVm::loadMoreComments,
            onOpenUser = onOpenUser,
            onReply = { target, topId -> commentVm.setReplyTarget(target, topId) },
            onLoadReplies = commentVm::loadReplies,
            onRetryReplies = commentVm::retryReplies,
            onToggleRepliesExpanded = commentVm::toggleRepliesExpanded,
            onDraftChange = commentVm::onCommentDraftChange,
            onPost = { commentVm.postComment() },
            onStampPick = { stampId -> commentVm.postComment(stampId) },
            ownUid = commentVm.ownUid,
            onDeleteComment = commentVm::deleteComment,
            filteredCount = filteredCount,
            showFilteredComments = showFilteredComments,
            onToggleShowFiltered = commentVm::toggleShowFilteredComments,
            translations = translations,
            translatingIds = translatingIds,
            onTranslateComment = commentVm::toggleTranslateComment,
        )
    }
}
