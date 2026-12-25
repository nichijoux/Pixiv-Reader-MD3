package com.pixiv.reader.core.comment.ui

import androidx.compose.runtime.Composable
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
    val comments by viewModel.thread.content.collectAsStateWithLifecycle()
    val sortOrder by viewModel.thread.order.collectAsStateWithLifecycle()
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    CommentPage(sortOrder, viewModel.thread::toggleSort, onBack, count = comments.items.size) { modifier ->
        BoundCommentListContent(viewModel = viewModel, onOpenUser = onOpenUser, modifier = modifier)
    }
}
