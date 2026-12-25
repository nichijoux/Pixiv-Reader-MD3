package com.pixiv.reader.feature.fanbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatFileSize
import com.pixiv.reader.feature.fanbox.state.FanboxPostViewModel

/**
 * header → 正文段（post.info，失败退 post.get 仅元数据）→ 受限帖赞助方案 → 评论，
 * 各段独立失败不塌整页。
 */
@Composable
fun FanboxPostRoute(
    onBack: (() -> Unit)?,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    viewModel: FanboxPostViewModel = hiltViewModel(),
    postId: String? = viewModel.postId,
) {
    val state by viewModel.controller.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resume() }
    val context = LocalContext.current

    FanboxPostLayout(
        id = postId.orEmpty(), state = state, controller = viewModel.controller,
        onBack = onBack, onOpenWeb = onOpenWeb, onOpenImage = onOpenImage,
        openLink = { link, title -> openFanboxLink(context, link, title, onOpenWeb) },
        formatBytes = ::formatFileSize,
    )
}
