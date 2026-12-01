package com.pixiv.reader.feature.illust

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.network.illust.IllustViewModel
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.IllustDetailContent
import com.pixiv.reader.core.ui.component.detail.IllustDetailSkeleton
import com.pixiv.reader.core.ui.component.detail.IllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.DetailActionBottomBar
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.computeDetailActionBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.layout.rememberBottomBarAutoHideController
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IllustDetailRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenComments: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    viewModel: IllustViewModel = hiltViewModel(),
) {
    val illust by viewModel.illust.collectAsStateWithLifecycle()
    // 取路由参数而非 illust.id：数据未到时也要能定位 hero key
    val routeIllustId by viewModel.illustIdFlow.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val ugoiraState by viewModel.ugoiraState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val bookmarkState by viewModel.bookmarkState.collectAsStateWithLifecycle()
    val isBookmarked = bookmarkState.isOn
    val isBookmarking = bookmarkState.inFlight
    val authorFollowState by viewModel.authorFollowState.collectAsStateWithLifecycle()
    val isAuthorFollowed = authorFollowState.isOn
    val isAuthorFollowing = authorFollowState.inFlight
    // 微标只读已提交生效的 committedRestrict，不跟弹层里的未确认选择
    val editorOpen by viewModel.bookmarkEditor.isOpen.collectAsStateWithLifecycle()
    val editorRestrict by viewModel.bookmarkEditor.restrict.collectAsStateWithLifecycle()
    val committedRestrict by viewModel.bookmarkEditor.committedRestrict.collectAsStateWithLifecycle()
    val editorSavedTags by viewModel.bookmarkEditor.savedTags.collectAsStateWithLifecycle()
    val editorAllTags by viewModel.bookmarkEditor.allTags.collectAsStateWithLifecycle()
    val editorTagsLoading by viewModel.bookmarkEditor.tagsLoading.collectAsStateWithLifecycle()
    val editorSaving by viewModel.isEditorSaving.collectAsStateWithLifecycle()
    val isPrivateBookmark = isBookmarked && committedRestrict == PixivConstants.RESTRICT_PRIVATE
    // illust.series 非空才显示追更按钮
    val seriesId = illust?.series?.id?.takeIf { it > 0L }
    val seriesWatchlistState by viewModel.seriesWatchlistState.collectAsStateWithLifecycle()
    val isSeriesWatchlisted = seriesWatchlistState.isOn
    val isSeriesWatchlisting = seriesWatchlistState.inFlight

    var currentPage by remember { mutableIntStateOf(0) }
    var menuExpanded by remember { mutableStateOf(false) }
    val navBarStyle = LocalBottomNavBarStyle.current
    val bottomBarPadding = computeDetailActionBarBottomPadding(navBarStyle)
    val autoHideController = rememberBottomBarAutoHideController()
    LaunchedEffect(routeIllustId, navBarStyle) {
        autoHideController.show()
    }
    val favoriteBounce = remember { Animatable(1f) }
    var wasBookmarked by remember(routeIllustId) { mutableStateOf(isBookmarked) }
    val haptic = rememberHapticCue()
    LaunchedEffect(isBookmarked) {
        val becameBookmarked = isBookmarked && !wasBookmarked
        wasBookmarked = isBookmarked
        if (becameBookmarked) {
            haptic(PixivHaptics.HapticCue.SUCCESS)
            favoriteBounce.snapTo(0.6f)
            favoriteBounce.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
    }
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    // 兜底清理：详情命中缓存或占位分支未组合时种子未消费，防过期封面被后续无关打开复用
    val heroKey = illustCoverKey(routeIllustId)
    // 种子在 Route 层消费一次再下发手机/平板两条链路：各自 consume 会互抢（取出即删，第二个拿到 null）
    val heroSeed = remember(heroKey) { HeroSeedStore.consume(heroKey) }
    DisposableEffect(heroKey) {
        onDispose { HeroSeedStore.clear(heroKey) }
    }
    // core:ui 不直接引用本模块 R，文案由这里下沉传入
    val illustDetailStrings = IllustDetailStrings(
        loadRetry = stringResource(R.string.illust_load_retry),
        fullscreen = stringResource(R.string.illust_action_fullscreen),
        statView = stringResource(R.string.illust_stat_view),
        statBookmark = stringResource(R.string.illust_stat_bookmark),
        statPages = stringResource(R.string.illust_stat_pages),
        expand = stringResource(R.string.illust_expand),
        collapse = stringResource(R.string.illust_collapse),
        follow = stringResource(R.string.illust_follow),
        followed = stringResource(R.string.illust_followed),
        related = stringResource(R.string.illust_section_related),
        bookmark = stringResource(R.string.illust_menu_bookmark),
        bookmarked = stringResource(R.string.illust_bookmarked),
        download = stringResource(R.string.illust_cd_download),
        comments = stringResource(R.string.illust_cd_comments),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.illust_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.illust_cd_back)
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.illust_cd_more)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            // 全 App 统一浮层：高圆角 + 抬高一层容器色
                            shape = AppShapes.large,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.illust_menu_download_original)) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Download,
                                        contentDescription = null
                                    )
                                },
                                onClick = { menuExpanded = false; viewModel.download() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(if (isBookmarked) R.string.illust_menu_unbookmark else R.string.illust_menu_bookmark)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                        contentDescription = null,
                                    )
                                },
                                onClick = { menuExpanded = false; viewModel.toggleBookmark() },
                            )
                            // 收藏设置：公开/私密 + 标签
                            DropdownMenuItem(
                                text = { Text(stringResource(CoreUiR.string.bookmark_edit_title)) },
                                leadingIcon = {
                                    Icon(Icons.Filled.Label, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.bookmarkEditor.open()
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        snackbarHost = { NotificationHost(notificationHostState) },
        contentWindowInsets = WindowInsets.statusBars,
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        val size = currentWindowSizeClass()
        val twoPane = size != WindowSizeClass.Compact
        val detailBottomPadding = Spacing.lg + bottomBarPadding
        val relatedItems by viewModel.relatedPaged.items.collectAsStateWithLifecycle()
        val relatedIsLoading by viewModel.relatedPaged.isLoading.collectAsStateWithLifecycle()
        val relatedIsLoadingMore by viewModel.relatedPaged.isLoadingMore.collectAsStateWithLifecycle()
        val relatedHasMore by viewModel.relatedPaged.hasMore.collectAsStateWithLifecycle()
        val relatedError by viewModel.relatedPaged.error.collectAsStateWithLifecycle()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(autoHideController.connection),
        ) {
            // 平板居中限宽，防止横屏下竖图封面按整屏宽放大导致 hero 目标矩形撑破视口
            AdaptiveContentBox {
                // hero 元素必须恒组合且唯一：有种子时 pager 直接以占位封面承载 hero，
                // 数据到达后同一容器原地转真图；skeleton 与 pager 互斥挂同 key 会重播进入动画
                val hasPagerContent = pages.isNotEmpty() || heroSeed != null
                when {
                    error != null && illust == null -> ErrorBox(
                        message = error?.let { stringResource(it.res, *it.args.toTypedArray()) },
                        onRetry = viewModel::load,
                    )
                    // 深链进入（无种子且数据未到）：完整骨架兜底
                    !hasPagerContent -> IllustDetailSkeleton()

                    else -> IllustDetailContent(
                        illust = illust,
                        pages = pages,
                        ugoiraState = ugoiraState,
                        relatedItems = relatedItems,
                        strings = illustDetailStrings,
                        onPageChange = { currentPage = it },
                        onOpenViewer = { onOpenViewer(illust?.id ?: 0L, it) },
                        onOpenUser = onOpenUser,
                        onOpenIllust = onOpenIllust,
                        onSearchTag = onSearchTag,
                        isAuthorFollowed = isAuthorFollowed,
                        isAuthorFollowing = isAuthorFollowing,
                        onToggleFollowAuthor = viewModel::toggleFollowAuthor,
                        isBookmarked = isBookmarked,
                        isBookmarking = isBookmarking,
                        onToggleBookmark = viewModel::toggleBookmark,
                        onDownload = viewModel::download,
                        onOpenComments = { onOpenComments(illust?.id ?: 0L) },
                        expandableIntro = !twoPane,
                        // 详情页操作走底部覆盖栏，标签下不再重复
                        showActionRow = false,
                        modifier = Modifier.fillMaxSize(),
                        seed = heroSeed,
                        heroIllustId = routeIllustId.takeIf { it > 0L },
                        bottomContentPadding = detailBottomPadding,
                        relatedIsLoading = relatedIsLoading,
                        relatedIsLoadingMore = relatedIsLoadingMore,
                        relatedHasMore = relatedHasMore,
                        relatedError = relatedError,
                        onLoadMoreRelated = viewModel::loadMoreRelated,
                        onRetryRelated = viewModel::loadRelated,
                        onToggleRelatedFavorite = viewModel::toggleRelatedFavorite,
                    )
                }
            }

            val actionIllust = illust
            if (actionIllust != null) {
                val pageToOpen = if (actionIllust.isGif()) 0 else currentPage
                val favoriteTint = MaterialTheme.extendedColors.favorite
                val actions = buildList {
                    add(
                        DetailBottomAction(
                            icon = Icons.Filled.Fullscreen,
                            label = stringResource(R.string.illust_action_fullscreen),
                            accent = SettingAccentViolet,
                            onClick = { onOpenViewer(actionIllust.id, pageToOpen) },
                        ),
                    )
                    add(
                        DetailBottomAction(
                            icon = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            label = stringResource(
                                when {
                                    isBookmarked && isPrivateBookmark -> CoreUiR.string.bookmark_private_cd
                                    isBookmarked -> R.string.illust_bookmarked
                                    else -> R.string.illust_menu_bookmark
                                },
                            ),
                            active = isBookmarked,
                            enabled = !isBookmarking,
                            accent = favoriteTint,
                            activeIconTint = favoriteTint,
                            iconModifier = Modifier.graphicsLayer {
                                scaleX = favoriteBounce.value
                                scaleY = favoriteBounce.value
                            },
                            onLongClick = viewModel.bookmarkEditor::open,
                            onClick = viewModel::toggleBookmark,
                        ),
                    )
                    if (seriesId != null) {
                        add(
                            DetailBottomAction(
                                icon = if (isSeriesWatchlisted) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
                                label = stringResource(
                                    if (isSeriesWatchlisted) R.string.illust_watchlisted else R.string.illust_watchlist,
                                ),
                                active = isSeriesWatchlisted,
                                enabled = !isSeriesWatchlisting,
                                accent = SettingAccentAmber,
                                onClick = viewModel::toggleSeriesWatchlist,
                            ),
                        )
                    }
                    add(
                        DetailBottomAction(
                            icon = Icons.Filled.Download,
                            label = stringResource(R.string.illust_cd_download),
                            accent = SettingAccentBlue,
                            onClick = viewModel::download,
                        ),
                    )
                    add(
                        DetailBottomAction(
                            icon = Icons.Filled.ModeComment,
                            label = stringResource(R.string.illust_cd_comments),
                            accent = SettingAccentTeal,
                            onClick = { onOpenComments(actionIllust.id) },
                        ),
                    )
                }
                DetailActionBottomBar(
                    actions = actions,
                    visible = autoHideController.isVisible,
                    style = navBarStyle,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    BookmarkEditSheet(
        visible = editorOpen,
        restrict = editorRestrict,
        savedTags = editorSavedTags,
        allTags = editorAllTags,
        tagsLoading = editorTagsLoading,
        saving = editorSaving,
        onDismiss = viewModel.bookmarkEditor::close,
        onRestrictChange = viewModel.bookmarkEditor::setRestrict,
        onToggleTag = viewModel.bookmarkEditor::toggleTag,
        onCreateTag = viewModel.bookmarkEditor::createTag,
        onConfirm = viewModel::saveBookmarkEditor,
    )
}

