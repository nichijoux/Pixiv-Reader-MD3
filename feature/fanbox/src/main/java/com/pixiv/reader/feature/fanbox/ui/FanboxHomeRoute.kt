package com.pixiv.reader.feature.fanbox.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.format.formatFileSize
import com.pixiv.reader.core.common.mapContent
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.network.fanbox.creatorPreview
import com.pixiv.reader.core.network.fanbox.postPreview
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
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
    val postsState = viewModel.postsPaged.collectAsPagedUiState()
    val postsRefreshing by viewModel.postsRefreshing.collectAsStateWithLifecycle()
    val creators by viewModel.creators.collectAsStateWithLifecycle()
    val creatorsRefreshing by viewModel.creatorsRefreshing.collectAsStateWithLifecycle()
    val sessionExpired by viewModel.sessionExpired.collectAsStateWithLifecycle()

    // Master-Detail：选中的帖子 id（平板详情 pane；手机端不启用恒为 null 不生效）
    val postVm: FanboxPostViewModel = hiltViewModel()
    var selectedPostId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(sessionExpired) {
        if (sessionExpired) selectedPostId = null
    }

    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    // 过期态在 401 时置位；登录换新 cookie 后无回调通知路径，只能借本页 ON_RESUME 重试
    // （首次进入过期态为 false，与 init 的加载不重复）
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && viewModel.sessionExpired.value) {
                viewModel.retry()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    FanboxHomeLayout(
        onBack = onBack, onOpenPost = onOpenPost, onOpenWeb = onOpenWeb,
        postsState = PagedUiState(
            postsState.items.map { it.postPreview() }, postsState.isLoading, postsState.isLoadingMore,
            postsState.hasMore, postsState.error, postsState.isStale,
        ),
        postsRefreshing = postsRefreshing,
        creators = creators.mapContent { rows -> rows.map { it.creatorPreview() } },
        creatorsRefreshing = creatorsRefreshing,
        sessionExpired = sessionExpired, selectedPostId = selectedPostId,
        onSelect = { id ->
            if (id != null && id == selectedPostId && postVm.post.value is FanboxPostState.Error) postVm.loadPost(id)
            selectedPostId = id
        },
        refreshPosts = viewModel::refreshPosts, retry = viewModel::retry,
        loadMorePosts = viewModel::loadMorePosts, loadCreators = viewModel::loadCreators,
        login = { onOpenWeb(FanboxHeaderInterceptor.FANBOX_LOGIN_URL, "") },
        formatMetric = { formatCount(it.toLong()) },
        snackbarHost = { NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding()) },
    ) {
        FanboxPostPane(selectedPostId, onOpenWeb, onOpenImage, postVm)
    }
}

@Composable
private fun FanboxPostPane(
    selectedPostId: String?,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    viewModel: FanboxPostViewModel,
) {
    // 选中变化 → 驱动 VM 加载对应帖子（全屏路由经 SavedStateHandle 取参，pane 手动驱动）
    LaunchedEffect(selectedPostId) {
        val id = selectedPostId
        if (id != null) viewModel.loadPost(id)
    }
    if (selectedPostId == null) {
        PanePlaceholder(text = stringResource(R.string.fanbox_pane_placeholder))
        return
    }
    val postState by viewModel.post.collectAsStateWithLifecycle()
    val plansState by viewModel.plans.collectAsStateWithLifecycle()
    val commentsState by viewModel.comments.collectAsStateWithLifecycle()
    if (viewModel.postId != selectedPostId) {
        LoadingBox()
        return
    }
    val context = LocalContext.current

    fun openLink(url: String) = openFanboxLink(context, url, postState.postOrNull?.title.orEmpty(), onOpenWeb)

    val postUrl = "${FanboxHeaderInterceptor.FANBOX_URL}posts/$selectedPostId"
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
    )
}
