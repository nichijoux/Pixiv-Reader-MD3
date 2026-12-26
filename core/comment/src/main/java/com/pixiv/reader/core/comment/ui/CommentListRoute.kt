package com.pixiv.reader.core.comment.ui

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.comment.state.CommentListViewModel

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
    CommentPane(viewModel, onOpenUser, onBack, inline = false)
}
