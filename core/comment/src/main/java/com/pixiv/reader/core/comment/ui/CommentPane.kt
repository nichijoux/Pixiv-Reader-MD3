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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.R
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.state.CommentSortOrder
import com.pixiv.reader.core.comment.state.CommentTarget
import com.pixiv.reader.core.network.illust.IllustViewModel
import com.pixiv.reader.core.ui.component.detail.IllustDetailPane
import com.pixiv.reader.core.ui.component.detail.IllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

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
    val sortOrder by commentVm.sortOrder.collectAsStateWithLifecycle()
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(commentVm.message, notificationHostState)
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
            CommentSortButton(
                sortOrder = sortOrder,
                onToggle = commentVm::toggleSortOrder,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        BoundCommentListContent(viewModel = commentVm, onOpenUser = onOpenUser)
    }
}

/** 作品详情 + 内嵌评论右栏（Master-Detail 宿主共用），自动托管 [IllustViewModel] 与 [CommentListViewModel]。 */
@Composable
fun IllustDetailWithCommentsPane(
    selectedId: Long?,
    placeholder: String,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit = {},
    onOpenBookmarkUsers: ((Long) -> Unit)? = null,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    detailVm: IllustViewModel = hiltViewModel(),
    commentVm: CommentListViewModel = hiltViewModel(),
) {
    IllustDetailPane(
        selectedId = selectedId,
        strings = strings,
        placeholder = placeholder,
        onOpenUser = onOpenUser,
        onOpenViewer = onOpenViewer,
        comments = { onBackToDetail ->
            CommentPane(commentVm = commentVm, onOpenUser = onOpenUser, onBackToDetail = onBackToDetail)
        },
        onOpenComments = { selectedId?.let { commentVm.switchTo(CommentTarget.ILLUST, it) } },
        viewModel = detailVm,
        onSearchTag = onSearchTag,
        onOpenBookmarkUsers = onOpenBookmarkUsers,
    )
}

@Composable
internal fun CommentSortButton(
    sortOrder: CommentSortOrder,
    onToggle: () -> Unit,
    tint: Color = Color.Unspecified,
) {
    val newest = sortOrder == CommentSortOrder.NEWEST_FIRST
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (newest) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
            contentDescription = stringResource(
                if (newest) R.string.comment_sort_newest_first else R.string.comment_sort_oldest_first,
            ),
            tint = if (tint == Color.Unspecified) androidx.compose.material3.LocalContentColor.current else tint,
        )
    }
}

@Composable
internal fun BoundCommentListContent(
    viewModel: CommentListViewModel,
    onOpenUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val comments by viewModel.sortedComments.collectAsStateWithLifecycle()
    val rawComments by viewModel.commentsPaged.items.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val isLoading by viewModel.commentsPaged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.commentsPaged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by viewModel.commentsPaged.hasMore.collectAsStateWithLifecycle()
    val error by viewModel.commentsPaged.error.collectAsStateWithLifecycle()
    val replies by viewModel.replies.collectAsStateWithLifecycle()
    val repliesLoading by viewModel.repliesLoading.collectAsStateWithLifecycle()
    val repliesFailed by viewModel.repliesFailed.collectAsStateWithLifecycle()
    val expandedReplies by viewModel.expandedReplies.collectAsStateWithLifecycle()
    val draft by viewModel.commentDraft.collectAsStateWithLifecycle()
    val replyTarget by viewModel.replyTarget.collectAsStateWithLifecycle()
    val stamps by viewModel.stamps.collectAsStateWithLifecycle()
    val filteredCount by viewModel.filteredCount.collectAsStateWithLifecycle()
    val showFilteredComments by viewModel.showFilteredComments.collectAsStateWithLifecycle()
    val translations by viewModel.translations.collectAsStateWithLifecycle()
    val translatingIds by viewModel.translatingIds.collectAsStateWithLifecycle()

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
        onLoadComments = viewModel::loadComments,
        onLoadMoreComments = viewModel::loadMoreComments,
        onOpenUser = onOpenUser,
        onReply = { target, topId -> viewModel.setReplyTarget(target, topId) },
        onLoadReplies = viewModel::loadReplies,
        onRetryReplies = viewModel::retryReplies,
        onToggleRepliesExpanded = viewModel::toggleRepliesExpanded,
        onDraftChange = { nextDraft ->
            val currentReplyName = replyTarget?.user?.name
            if (!currentReplyName.isNullOrBlank() && !nextDraft.startsWith("@$currentReplyName ")) {
                viewModel.setReplyTarget(null, null)
            }
            viewModel.onCommentDraftChange(nextDraft)
        },
        onPost = { viewModel.postComment() },
        onStampPick = { stampId -> viewModel.postComment(stampId) },
        ownUid = viewModel.ownUid,
        onDeleteComment = viewModel::deleteComment,
        filteredCount = filteredCount,
        showFilteredComments = showFilteredComments,
        onToggleShowFiltered = viewModel::toggleShowFilteredComments,
        translations = translations,
        translatingIds = translatingIds,
        onTranslateComment = viewModel::toggleTranslateComment,
        modifier = modifier,
    )
}
