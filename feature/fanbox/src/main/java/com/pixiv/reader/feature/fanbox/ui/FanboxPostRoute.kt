package com.pixiv.reader.feature.fanbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatFileSize
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.feature.fanbox.R
import com.pixiv.reader.feature.fanbox.state.FanboxPostViewModel

/**
 * header → 正文段（post.info，失败退 post.get 仅元数据）→ 受限帖赞助方案 → 评论，
 * 各段独立失败不塌整页。
 */
@Composable
fun FanboxPostRoute(
    onBack: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    viewModel: FanboxPostViewModel = hiltViewModel(),
) {
    val postState by viewModel.post.collectAsStateWithLifecycle()
    val plansState by viewModel.plans.collectAsStateWithLifecycle()
    val commentsState by viewModel.comments.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 兜底「在网页中打开」与外链路由共用
    val postUrl = "${FanboxHeaderInterceptor.FANBOX_URL}posts/${viewModel.postId}"
    val title = postState.postOrNull?.title.orEmpty().ifEmpty { stringResource(R.string.fanbox_post_title) }

    fun openLink(url: String) = openFanboxLink(context, url, title, onOpenWeb)

    FanboxPostLayout(title, postUrl, onBack, onOpenWeb, postLoaded = postState.postOrNull != null) { modifier ->
        FanboxPostContent(
            postState = postState,
            plansState = plansState,
            commentsState = commentsState,
            postUrl = postUrl,
            onRetry = viewModel::retry,
            onRetryPlans = viewModel::retryPlans,
            onRetryComments = viewModel::retryComments,
            onOpenWeb = onOpenWeb,
            onOpenImage = onOpenImage,
            openLink = ::openLink,
            formatBytes = ::formatFileSize,
            modifier = modifier,
        )
    }
}
