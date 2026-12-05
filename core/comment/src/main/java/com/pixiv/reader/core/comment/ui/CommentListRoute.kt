package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.pixiv.reader.core.comment.R
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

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
                actions = { CommentSortButton(sortOrder = sortOrder, onToggle = viewModel::toggleSortOrder) },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        // 沉浸式：列表铺满到屏幕底部，输入条作为 overlay 浮在列表上方
        BoundCommentListContent(
            viewModel = viewModel,
            onOpenUser = onOpenUser,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}
