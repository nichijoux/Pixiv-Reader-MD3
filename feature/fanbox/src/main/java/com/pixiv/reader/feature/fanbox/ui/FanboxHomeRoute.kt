package com.pixiv.reader.feature.fanbox.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder
import com.pixiv.reader.feature.fanbox.R
import com.pixiv.reader.feature.fanbox.state.FanboxHomeViewModel
import com.pixiv.reader.feature.fanbox.state.FanboxPostState
import com.pixiv.reader.feature.fanbox.state.FanboxPostViewModel

/**
 * 平板（内容区 ≥704dp）启用 Master-Detail：帖子卡点击右栏滑入详情 pane，手机退化为全屏路由。
 * 会话过期（401）时以「重新登录」引导代替普通错误态，从登录页返回本页自动重试。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FanboxHomeRoute(
    onBack: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    viewModel: FanboxHomeViewModel = hiltViewModel(),
) {
    val home = viewModel.home
    val posts by home.posts.collectAsStateWithLifecycle()
    val creators by home.creators.result.collectAsStateWithLifecycle()
    val creatorsRefreshing by home.creators.refreshing.collectAsStateWithLifecycle()

    // Master-Detail：选中的帖子 id（平板详情 pane；手机端不启用恒为 null 不生效）
    val postVm: FanboxPostViewModel = hiltViewModel()
    var selectedPostId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = posts.visiblePostId(selectedPostId)
    LaunchedEffect(selected) { postVm.loadPost(selected) }
    LaunchedEffect(posts, selectedPostId) {
        if (!posts.loading && selected == null) selectedPostId = null
    }

    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resume() }

    FanboxHomeLayout(
        onBack = onBack, onOpenPost = onOpenPost, onOpenWeb = onOpenWeb,
        postsState = posts, creators = creators, creatorsRefreshing = creatorsRefreshing,
        selectedPostId = selected,
        onSelect = { id ->
            if (id != null && id == selected && postVm.controller.state.value.post is FanboxPostState.Error) {
                postVm.controller.retry()
            }
            selectedPostId = id
        },
        refreshPosts = home::refreshPosts, retry = home::retry,
        loadMorePosts = home::loadMorePosts, loadCreators = home::loadCreators,
        login = { onOpenWeb(FanboxHeaderInterceptor.FANBOX_LOGIN_URL, "") },
        formatMetric = { formatCount(it.toLong()) },
        snackbarHost = { NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding()) },
    ) {
        if (selected == null) PanePlaceholder(text = stringResource(R.string.fanbox_pane_placeholder))
        else FanboxPostRoute(null, onOpenWeb, onOpenImage, postVm, selected)
    }
}
