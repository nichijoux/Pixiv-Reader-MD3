package com.pixiv.reader.feature.fanbox.ui

import com.pixiv.reader.feature.fanbox.state.FanboxSession
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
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
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.network.fanbox.FANBOX_WEB_URL
import com.pixiv.reader.core.network.fanbox.FanboxCreatorPreview
import com.pixiv.reader.core.network.fanbox.FanboxPostPreview
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.card.IconCount
import com.pixiv.reader.core.ui.component.card.StatusPill
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.AccentIconBadgeCircle
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.network.fanbox.FanboxPosts
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private enum class FanboxHomeTab(val labelRes: UiStringId) {
    POSTS(Res.string.fanbox_tab_posts),
    CREATORS(Res.string.fanbox_tab_creators),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FanboxHomeLayout(
    session: FanboxSession,
    onBack: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (FanboxPostPreview, String, String) -> Unit,
    onExternal: (String) -> Unit,
    formatBytes: (Long) -> String,
    formatMetric: (Int) -> String,
    snackbarHost: @Composable () -> Unit = {},
) {
    val home = requireNotNull(session.home)
    val postsState by home.posts.collectAsState()
    val creators by home.creators.result.collectAsState()
    val creatorsRefreshing by home.creators.refreshing.collectAsState()
    var requested by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedPostId = postsState.visiblePostId(requested)
    LaunchedEffect(home, selectedPostId) { session.select(selectedPostId) }
    LaunchedEffect(postsState, requested) {
        if (!postsState.loading && selectedPostId == null) requested = null
    }
    fun onSelect(id: String?) {
        // 点击时再读取选择，避免每次开合都替换所有帖子的回调。重复点击由会话复核可见性并重试。
        if (id != null && requested == id) session.select(id) else requested = id
    }
    Scaffold(
        topBar = {
            BackTopAppBar(
                title = "FANBOX",
                onBack = detailPaneBackAction(selectedPostId, onBack),
            )
        },
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        // 平板 Master-Detail：主列表左移 + 右侧详情 pane（手机不启用，退化为主列表原样）
        ListDetailOverlay(
            selected = selectedPostId,
            onClose = { onSelect(null) },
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
                                    onRefresh = home::refreshPosts,
                                    onRetry = home::retry,
                                    onLoadMore = home::loadMorePosts,
                                    formatMetric = formatMetric,
                                    onOpenPost = { id -> if (detailPaneEnabled) onSelect(id) else onOpenPost(id) },
                                    onLoginAgain = { onOpenWeb("${FANBOX_WEB_URL}login", "") },
                                )
                                FanboxHomeTab.CREATORS -> CreatorsPage(
                                    state = creators,
                                    isRefreshing = creatorsRefreshing,
                                    onRefresh = { home.loadCreators(true) },
                                    onRetry = { home.loadCreators(false) },
                                    onOpenCreator = { creatorId, name ->
                                        onOpenWeb("${FANBOX_WEB_URL}@$creatorId", name)
                                    },
                                )
                            }
                        }
                    }
                }
            },
            detailPane = {
                if (selectedPostId == null) PanePlaceholder(stringResource(Res.string.fanbox_pane_placeholder))
                else FanboxArticlePage(
                    selectedPostId, session.article, null, onOpenWeb, onOpenImage, onExternal, formatBytes,
                )
            },
        )
    }
}

/**
 * 投稿流页：需要登录/过期 → 登录引导；首载中 / 错误 / 空三态；列表 + 下拉刷新 + 触底加载。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostsPage(
    state: FanboxPosts,
    formatMetric: (Int) -> String,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenPost: (String) -> Unit,
    onLoginAgain: () -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    RefreshHapticEffect(state.refreshing)
    val error = if (state.failed) stringResource(Res.string.load_more_failed_retry) else null
    when {
        state.expired -> SessionExpiredBox(onLoginAgain = onLoginAgain, onRetry = onRetry)
        else -> when (feedPhase(loading = state.loading, hasItems = state.items.isNotEmpty(), hasError = state.failed)) {
            FeedPhase.LOADING -> FanboxPostSkeleton()
            FeedPhase.ERROR -> ErrorBox(message = error, onRetry = onRetry)
            FeedPhase.EMPTY, FeedPhase.CONTENT -> PullToRefreshBox(
                isRefreshing = state.refreshing,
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
                    if (state.items.isEmpty() && state.cursor == null) {
                        item { EmptyBox(stringResource(Res.string.fanbox_empty_posts), Modifier.fillParentMaxSize()) }
                    }
                    items(state.items, key = { it.id }) { post ->
                        FanboxPostCard(
                            post = post, formatMetric = formatMetric,
                            onClick = { onOpenPost(post.id) },
                            // 进场淡入 + 翻页追加时位置平滑过渡
                            modifier = animateFeedItem(Modifier, motionScheme),
                        )
                    }
                    loadMoreFooter(
                        hasMore = state.cursor != null,
                        isLoadingMore = state.loadingMore,
                        autoLoad = state.items.isNotEmpty(),
                        onLoadMore = onLoadMore,
                        error = error,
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
internal fun SessionExpiredBox(onLoginAgain: () -> Unit, onRetry: () -> Unit) {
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
            text = stringResource(Res.string.fanbox_session_expired),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = Spacing.lg),
        )
        Text(
            text = stringResource(Res.string.fanbox_session_expired_hint),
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
            Text(stringResource(Res.string.fanbox_login_again))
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
            Text(stringResource(Res.string.fanbox_retry))
        }
    }
}

@Composable
private fun FanboxPostCard(post: FanboxPostPreview, formatMetric: (Int) -> String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fallbackTitle = stringResource(Res.string.fanbox_post_title)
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
                val excerpt = post.excerpt.takeUnless { post.isRestricted }.orEmpty()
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
                            text = stringResource(Res.string.fanbox_fee_required, post.feeRequired),
                            container = MaterialTheme.colorScheme.primaryContainer,
                            content = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        post.isRestricted -> FanboxBadge(
                            text = stringResource(Res.string.fanbox_restricted_badge),
                            container = MaterialTheme.colorScheme.surfaceVariant,
                            content = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        else -> FanboxBadge(
                            text = stringResource(Res.string.fanbox_fee_free),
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
                        text = formatMetric(post.likeCount),
                        iconTint = resolveAccent(SettingAccentPink),
                    )
                    IconCount(
                        icon = Icons.Filled.ModeComment,
                        text = formatMetric(post.commentCount),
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
    state: LoadState<List<FanboxCreatorPreview>>,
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
                        item { EmptyBox(stringResource(Res.string.fanbox_empty_creators), Modifier.fillParentMaxSize()) }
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
private fun FanboxCreatorCard(creator: FanboxCreatorPreview, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
                                text = stringResource(Res.string.fanbox_supported),
                                container = MaterialTheme.colorScheme.primaryContainer,
                                content = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(start = Spacing.xs),
                            )
                        } else if (creator.isFollowed) {
                            FanboxBadge(
                                text = stringResource(Res.string.fanbox_followed),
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
            val previews = creator.previews
            if (previews.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    modifier = Modifier.padding(top = Spacing.sm),
                ) {
                    previews.forEach { item ->
                        PixivImage(
                            url = item,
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
