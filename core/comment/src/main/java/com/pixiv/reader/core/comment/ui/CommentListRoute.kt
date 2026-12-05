package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.comment.R
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.state.CommentSortOrder

/**
 * 全屏评论页（路由 `comments/{type}/{targetId}`）：回复后输入框预填 `@昵称 ` 胶囊（发 `parent_comment_id`），
 * 胶囊被退格删除时联动取消回复态；排序切换为纯客户端排序。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentListRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: CommentListViewModel = hiltViewModel(),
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
    // 回复胶囊被退格删掉时（草稿失去 @前缀）联动取消回复态；VM 预填的前缀不会误触发
    LaunchedEffect(replyTarget, draft) {
        val name = replyTarget?.user?.name.orEmpty()
        // 空白昵称的回复目标无 @前缀，跳过联动避免误取消
        if (replyTarget != null && name.isNotBlank() && !draft.startsWith("@$name ")) {
            viewModel.setReplyTarget(null, null)
        }
    }

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    // 触底加载由 CommentListContent 内部的列表状态负责，本页不得重复触发（会双请求）

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.core_comment_title, comments.size)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(UiR.string.core_cd_back))
                    }
                },
                // 仅重排已加载评论，图标方向与当前排序一致
                actions = {
                    IconButton(onClick = viewModel::toggleSortOrder) {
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
                        )
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        // 沉浸式：列表铺满到屏幕底部，输入条作为 overlay 浮在列表上方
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
            onDraftChange = viewModel::onCommentDraftChange,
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
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}
