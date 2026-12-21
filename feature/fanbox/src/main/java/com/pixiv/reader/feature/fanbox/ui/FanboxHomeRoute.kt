package com.pixiv.reader.feature.fanbox.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.FanboxCreator
import com.pixiv.api.model.FanboxPost
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.ui.component.card.IconCount
import com.pixiv.reader.core.ui.component.card.StatusPill
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.input.AccentIconBadgeCircle
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.fanbox.R
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.feature.fanbox.state.FanboxCreatorsState
import com.pixiv.reader.feature.fanbox.state.FanboxHomeViewModel
import com.pixiv.reader.feature.fanbox.state.FanboxPostState
import com.pixiv.reader.feature.fanbox.state.FanboxPostViewModel
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private enum class FanboxHomeTab(@param:StringRes val labelRes: Int) {
    POSTS(R.string.fanbox_tab_posts),
    CREATORS(R.string.fanbox_tab_creators),
}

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

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = "FANBOX",
                onBack = detailPaneBackAction(selectedPostId, onBack),
            )
        },
        snackbarHost = {
            NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding())
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        // 平板 Master-Detail：主列表左移 + 右侧详情 pane（手机不启用，退化为主列表原样）
        ListDetailOverlay(
            selected = selectedPostId,
            onClose = { selectedPostId = null },
            // 消费已应用的 padding，pane 内系统栏 inset 自适应
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            listContent = { listMax, detailPaneEnabled ->
                AdaptiveContentBox(maxWidth = listMax) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SegmentedPager(
                            tabs = FanboxHomeTab.entries,
                            onSelect = {},
                            tabLabel = { it.labelRes },
                        ) { _, tab ->
                            when (tab) {
                                FanboxHomeTab.POSTS -> PostsPage(
                                    state = postsState,
                                    isRefreshing = postsRefreshing,
                                    sessionExpired = sessionExpired,
                                    onRefresh = viewModel::refreshPosts,
                                    onRetry = viewModel::retry,
                                    onLoadMore = viewModel::loadMorePosts,
                                    // 平板（pane 启用）→ 选中进右栏详情；手机 → 全屏路由跳转
                                    onOpenPost = { id ->
                                        if (detailPaneEnabled) {
                                            if (id == selectedPostId && postVm.post.value is FanboxPostState.Error) {
                                                postVm.loadPost(id)
                                            }
                                            selectedPostId = id
                                        } else onOpenPost(id)
                                    },
                                    onLoginAgain = { onOpenWeb(FanboxHeaderInterceptor.FANBOX_LOGIN_URL, "") },
                                )
                                FanboxHomeTab.CREATORS -> CreatorsPage(
                                    state = creators,
                                    isRefreshing = creatorsRefreshing,
                                    onRefresh = { viewModel.loadCreators(isRefresh = true) },
                                    onRetry = { viewModel.loadCreators(isRefresh = false) },
                                    onOpenCreator = { creatorId, name ->
                                        onOpenWeb("${FanboxHeaderInterceptor.FANBOX_URL}@$creatorId", name)
                                    },
                                )
                            }
                        }
                    }
                }
            },
            detailPane = {
                // 右侧详情 pane：内嵌 FanboxPostViewModel（同一 backstack entry 作用域）
                FanboxPostPane(
                    selectedPostId = selectedPostId,
                    onOpenWeb = onOpenWeb,
                    onOpenImage = onOpenImage,
                    viewModel = postVm,
                )
            },
        )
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
    )
}

/**
 * 投稿流页：需要登录/过期 → 登录引导；首载中 / 错误 / 空三态；列表 + 下拉刷新 + 触底加载。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostsPage(
    state: PagedUiState<FanboxPost>,
    isRefreshing: Boolean,
    sessionExpired: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPost: (String) -> Unit,
    onLoginAgain: () -> Unit,
) {
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    RefreshHapticEffect(isRefreshing)
    // 登录引导优先级最高（即使有残留数据也整页替换）；其余按集中判定的互斥四态
    when {
        sessionExpired -> SessionExpiredBox(onLoginAgain = onLoginAgain, onRetry = onRetry)
        else -> when (feedPhase(loading = state.isLoading, hasItems = state.items.isNotEmpty(), hasError = state.error != null)) {
            FeedPhase.LOADING -> FanboxPostSkeleton()
            FeedPhase.ERROR -> ErrorBox(message = state.error, onRetry = onRetry)
            FeedPhase.EMPTY, FeedPhase.CONTENT -> PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        top = Spacing.sm,
                        end = Spacing.lg,
                        bottom = Spacing.sm + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (state.items.isEmpty()) {
                        item { EmptyBox(stringResource(R.string.fanbox_empty_posts), Modifier.fillParentMaxSize()) }
                    }
                    items(state.items, key = { it.id }) { post ->
                        FanboxPostCard(
                            post = post,
                            onClick = { onOpenPost(post.id) },
                            // 进场淡入 + 翻页追加时位置平滑过渡
                            modifier = animateFeedItem(Modifier, motionScheme),
                        )
                    }
                    loadMoreFooter(
                        hasMore = state.hasMore,
                        isLoadingMore = state.isLoadingMore,
                        onLoadMore = onLoadMore,
                        error = state.error,
                    )
                }
            }
        }
    }
}

/**
 * 登录引导（401 未登录或会话失效时整页展示）：去网页登录 + 返回后刷新。
 */
@Composable
private fun SessionExpiredBox(onLoginAgain: () -> Unit, onRetry: () -> Unit) {
    val haptic = rememberHapticCue()
    val loginInteraction = remember { MutableInteractionSource() }
    val retryInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier.fillMaxSize().padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AccentIconBadgeCircle(
            icon = Icons.Filled.Lock,
            accent = SettingAccentAmber,
            size = 64.dp,
            iconSize = 28.dp,
        )
        Text(
            text = stringResource(R.string.fanbox_session_expired),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = Spacing.lg),
        )
        Text(
            text = stringResource(R.string.fanbox_session_expired_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.xs),
        )
        Button(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onLoginAgain()
            },
            interactionSource = loginInteraction,
            shape = AppShapes.pill,
            modifier = Modifier
                .padding(top = Spacing.lg)
                .pressScale(loginInteraction),
        ) {
            Text(stringResource(R.string.fanbox_login_again))
        }
        // 网页登录返回后由此恢复（同时复位过期态）
        TextButton(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onRetry()
            },
            interactionSource = retryInteraction,
            shape = AppShapes.pill,
            modifier = Modifier
                .padding(top = Spacing.xs)
                .pressScale(retryInteraction),
        ) {
            Text(stringResource(R.string.fanbox_retry))
        }
    }
}

@Composable
private fun FanboxPostCard(post: FanboxPost, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fallbackTitle = stringResource(R.string.fanbox_post_title)
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    Card(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        interactionSource = interaction,
        shape = AppShapes.cardLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interaction),
    ) {
        Column {
            if (post.coverUrl.isNotEmpty()) {
                PixivImage(
                    url = post.coverUrl,
                    contentDescription = post.title,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
            }
            Column(modifier = Modifier.padding(Spacing.md)) {
                Text(
                    text = post.title.orEmpty().ifEmpty { fallbackTitle },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = Spacing.xs),
                ) {
                    UserAvatar(
                        name = post.user?.name,
                        avatarUrl = post.user?.iconUrl,
                        modifier = Modifier.size(Sizes.s24),
                    )
                    Text(
                        text = post.user?.name.orEmpty(),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = Spacing.xs).weight(1f),
                    )
                    Text(
                        text = formatFanboxDate(post.publishedDatetime),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // 列表接口常为空串，空则不占位
                val excerpt = post.excerpt.orEmpty()
                if (excerpt.isNotBlank()) {
                    Text(
                        text = excerpt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
                val tags = remember(post.tags) {
                    post.tags.orEmpty().asSequence().filter(String::isNotEmpty).joinToString("  ") { "#$it" }
                }
                if (tags.isNotEmpty()) {
                    Text(
                        text = tags,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = Spacing.sm),
                ) {
                    when {
                        post.feeRequired > 0 -> FanboxBadge(
                            text = stringResource(R.string.fanbox_fee_required, post.feeRequired),
                            container = MaterialTheme.colorScheme.primaryContainer,
                            content = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        post.isRestricted -> FanboxBadge(
                            text = stringResource(R.string.fanbox_restricted_badge),
                            container = MaterialTheme.colorScheme.surfaceVariant,
                            content = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        else -> FanboxBadge(
                            text = stringResource(R.string.fanbox_fee_free),
                            container = MaterialTheme.colorScheme.surfaceVariant,
                            content = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (post.hasAdultContent) {
                        FanboxBadge(
                            text = "R-18",
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconCount(
                        icon = Icons.Filled.Favorite,
                        text = formatCount(post.likeCount.toLong()),
                        iconTint = resolveAccent(SettingAccentPink),
                    )
                    IconCount(
                        icon = Icons.Filled.ModeComment,
                        text = formatCount(post.commentCount.toLong()),
                        iconTint = resolveAccent(SettingAccentBlue),
                        modifier = Modifier.padding(start = Spacing.md),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreatorsPage(
    state: FanboxCreatorsState,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onOpenCreator: (String, String) -> Unit,
) {
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    RefreshHapticEffect(isRefreshing)
    when (state) {
        LoadState.Loading -> LoadingBox()
        is LoadState.Error -> ErrorBox(message = state.message, onRetry = onRetry)
        is LoadState.Content -> {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        top = Spacing.sm,
                        end = Spacing.lg,
                        bottom = Spacing.sm + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (state.data.isEmpty()) {
                        item { EmptyBox(stringResource(R.string.fanbox_empty_creators), Modifier.fillParentMaxSize()) }
                    }
                    items(
                        state.data,
                        key = { it.creatorId ?: it.user?.userId ?: it.hashCode().toString() },
                    ) { creator ->
                        FanboxCreatorCard(
                            creator = creator,
                            onClick = {
                                creator.creatorId?.let { id -> onOpenCreator(id, creator.user?.name.orEmpty()) }
                            },
                            // 进场淡入 + 刷新时位置平滑过渡
                            modifier = animateFeedItem(Modifier, motionScheme),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FanboxCreatorCard(creator: FanboxCreator, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    Card(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        interactionSource = interaction,
        shape = AppShapes.cardLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interaction),
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(
                    name = creator.user?.name,
                    avatarUrl = creator.user?.iconUrl,
                    modifier = Modifier.size(Sizes.s40),
                )
                Column(modifier = Modifier.weight(1f).padding(start = Spacing.sm)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = creator.user?.name.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (creator.isSupported) {
                            FanboxBadge(
                                text = stringResource(R.string.fanbox_supported),
                                container = MaterialTheme.colorScheme.primaryContainer,
                                content = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(start = Spacing.xs),
                            )
                        } else if (creator.isFollowed) {
                            FanboxBadge(
                                text = stringResource(R.string.fanbox_followed),
                                container = MaterialTheme.colorScheme.surfaceVariant,
                                content = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = Spacing.xs),
                            )
                        }
                    }
                    // 服务端常给 null，可空展示
                    val category = creator.category.orEmpty()
                    if (category.isNotBlank()) {
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = Spacing.xxs),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // description 跨模块属性，先落局部变量再判空（isNullOrBlank 后无法智能转换）
            val description = creator.description
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
            val previews = remember(creator.profileItems) { creator.profileItems.orEmpty().take(4) }
            if (previews.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    modifier = Modifier.padding(top = Spacing.sm),
                ) {
                    previews.forEach { item ->
                        PixivImage(
                            url = item.thumbnailUrl ?: item.imageUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(4f / 3f)
                                .clip(MaterialTheme.shapes.small),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FanboxBadge(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) = StatusPill(
    text = text,
    container = container,
    content = content,
    style = MaterialTheme.typography.labelSmall,
    horizontalPadding = Spacing.xsPlus,
    verticalPadding = Spacing.xxs,
    modifier = modifier,
)
