package com.pixiv.reader.core.comment.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

/**
 * 全屏评论页（路由 `comments/{type}/{targetId}`）：回复后输入框预填 `@昵称 ` 胶囊（发 `parent_comment_id`），
 * 胶囊被退格删除时联动取消回复态；排序切换为纯客户端排序。
 */
@Composable
fun CommentListRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: CommentListViewModel = hiltViewModel(),
) {
    val comments by viewModel.sortedComments.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val draft by viewModel.commentDraft.collectAsStateWithLifecycle()
    val replyTarget by viewModel.replyTarget.collectAsStateWithLifecycle()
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

    CommentPage(sortOrder, viewModel::toggleSortOrder, onBack, count = comments.size) { modifier ->
        BoundCommentListContent(viewModel = viewModel, onOpenUser = onOpenUser, modifier = modifier)
    }
}
