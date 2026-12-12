package com.pixiv.reader.feature.illust

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.illust.IllustViewModel
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore
import com.pixiv.reader.core.ui.component.detail.IllustDetailContent
import com.pixiv.reader.core.ui.component.detail.IllustDetailSkeleton
import com.pixiv.reader.core.ui.component.detail.IllustInfoSkeleton
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.detail.rememberFavoriteBounceScale
import com.pixiv.reader.core.ui.component.detail.rememberIllustDetailPagingState
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BottomBarPanelAction
import com.pixiv.reader.core.ui.component.layout.BottomBarPanelState
import com.pixiv.reader.core.ui.component.layout.DetailActionBottomBar
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.computeDetailActionBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.layout.rememberBottomBarAutoHideController
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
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
    onOpenBookmarkUsers: (Long) -> Unit = {},
    onSearchTag: (String) -> Unit,
    viewModel: IllustViewModel = hiltViewModel(),
) {
    val illust by viewModel.illust.collectAsStateWithLifecycle()
    // 取路由参数而非 illust.id：数据未到时也要能定位 hero key
    val routeIllustId by viewModel.illustIdFlow.collectAsStateWithLifecycle()
    // 路由首次组合锁定初始作品 ID 与横滑会话，后续横滑切图复用本路由实例且不影响返回栈上层会话
    val initialRouteId = remember { routeIllustId }
    val browseSession = remember(initialRouteId) {
        IllustBrowseSessionStore.consumeFor(initialRouteId)
    }
    val sessionIds = remember(browseSession) { browseSession?.illustIds ?: listOf(initialRouteId) }
    val hasSwipeSession = sessionIds.size > 1
    val illustPagerState = rememberPagerState(
        initialPage = (browseSession?.initialIndex ?: 0).coerceIn(0, (sessionIds.size - 1).coerceAtLeast(0)),
        pageCount = { sessionIds.size },
    )
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val ugoiraState by viewModel.ugoiraState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val bookmarkState by viewModel.bookmarkState.collectAsStateWithLifecycle()
    val isBookmarked = bookmarkState.isOn
    val isBookmarking = bookmarkState.inFlight
    val authorFollowState by viewModel.authorFollowState.collectAsStateWithLifecycle()
    // 微标只读已提交生效的 committedRestrict，不跟弹层里的未确认选择
    val committedRestrict by viewModel.bookmarkEditor.committedRestrict.collectAsStateWithLifecycle()
    val editorSaving by viewModel.isEditorSaving.collectAsStateWithLifecycle()
    val isPrivateBookmark = isBookmarked && committedRestrict == PixivConstants.RESTRICT_PRIVATE
    // illust.series 非空才显示追更按钮
    val seriesId = illust?.series?.id?.takeIf { it > 0L }
    val seriesWatchlistState by viewModel.seriesWatchlistState.collectAsStateWithLifecycle()

    val activeIllust = illust?.takeIf { it.id == routeIllustId }
    val activePages = if (activeIllust != null) pages else emptyList()
    val pagingState = key(routeIllustId) { rememberIllustDetailPagingState(activePages.size) }
    val currentPage = pagingState.currentPage
    val reverseImageUrl = activePages.getOrNull(currentPage)?.let { it.displayUrl ?: it.originalUrl }
        ?: activeIllust?.image_urls?.large
        ?: activeIllust?.image_urls?.medium
    val panelState = remember(routeIllustId) { BottomBarPanelState() }
    var menuExpanded by remember { mutableStateOf(false) }
    val navBarStyle = LocalBottomNavBarStyle.current
    val bottomBarPadding = computeDetailActionBarBottomPadding(navBarStyle)
    val autoHideController = rememberBottomBarAutoHideController()
    LaunchedEffect(routeIllustId, navBarStyle) {
        autoHideController.show()
    }
    val favoriteScale = rememberFavoriteBounceScale(routeIllustId, isBookmarked)
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    // 兜底清理：详情命中缓存或占位分支未组合时种子未消费，防过期封面被后续无关打开复用
    val initialHeroKey = illustCoverKey(initialRouteId)
    // 种子在 Route 层消费一次再下发手机/平板两条链路：各自 consume 会互抢（取出即删，第二个拿到 null）
    val initialHeroSeed = remember(initialHeroKey) { HeroSeedStore.consume(initialHeroKey) }
    DisposableEffect(initialHeroKey) {
        onDispose { HeroSeedStore.clear(initialHeroKey) }
    }
    // 横滑落页后切换 ViewModel 目标并同步更新 hero activeKey，确保按返回时不会错位飞回原卡片
    LaunchedEffect(hasSwipeSession, illustPagerState.settledPage) {
        if (!hasSwipeSession) return@LaunchedEffect
        val targetId = sessionIds.getOrNull(illustPagerState.settledPage) ?: return@LaunchedEffect
        if (targetId != routeIllustId) {
            panelState.dismiss()
            HeroSeedStore.activate(illustCoverKey(targetId))
            viewModel.switchTo(targetId)
        }
    }

    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    val backOrClosePanel: () -> Unit = {
        if (panelState.expanded) panelState.dismiss() else onBack()
    }
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        if (menuExpanded) menuExpanded = false else backOrClosePanel()
                        true
                    }
                    Key.DirectionRight, Key.DirectionLeft -> {
                        val step = if (event.key == Key.DirectionRight) 1 else -1
                        val target = illustPagerState.currentPage + step
                        if (!panelState.expanded && hasSwipeSession && target in sessionIds.indices) {
                            scope.launch { illustPagerState.animateScrollToPage(target) }
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .focusRequester(focusRequester)
            .focusable(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.illust_title)) },
                navigationIcon = {
                    IconButton(onClick = backOrClosePanel) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.illust_cd_back)
                        )
                    }
                },
                actions = {
                    if (hasSwipeSession) {
                        Text(
                            text = "${illustPagerState.currentPage + 1} / ${sessionIds.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = Spacing.xs),
                        )
                    }
                    Box {
                        IconButton(
                            onClick = {
                                panelState.dismiss()
                                menuExpanded = true
                            },
                            modifier = Modifier.appTourTarget(
                                target = AppTourTarget.ILLUST_MORE_MENU,
                                shape = RevealShape.Circle,
                                padding = PaddingValues(4.dp),
                            ),
                        ) {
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
                            IllustDownloadMenuItems(
                                isAnimated = activeIllust?.isGif() == true,
                                enabled = activeIllust != null,
                                onDismiss = { menuExpanded = false },
                                onDownload = viewModel::download,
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
                            IllustBookmarkSettingsMenuItem(
                                enabled = activeIllust != null,
                                onOpen = {
                                    menuExpanded = false
                                    viewModel.bookmarkEditor.open()
                                },
                            )
                            ReverseSearchMenuItems(imageUrl = reverseImageUrl, onDismiss = { menuExpanded = false })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        snackbarHost = { NotificationHost(notificationHostState) },
        contentWindowInsets = WindowInsets.statusBars,
    ) { padding ->
        val twoPane = currentWindowSizeClass() != WindowSizeClass.Compact
        val detailBottomPadding = Spacing.lg + bottomBarPadding
        val related = viewModel.relatedPaged.collectAsPagedUiState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(autoHideController.connection),
        ) {
            // 平板居中限宽，防止横屏下竖图封面按整屏宽放大导致 hero 目标矩形撑破视口
            AdaptiveContentBox {
                val activeUgoira = if (activeIllust != null) ugoiraState else com.pixiv.reader.core.network.ugoira.UgoiraState.Idle
                val activeRelated = if (activeIllust != null) related.items else emptyList()

                @Composable
                fun ActiveDetailBody(pageSeed: HeroSeed?) {
                    // hero 元素必须恒组合且唯一：有种子时 pager 直接以占位封面承载 hero，
                    // 数据到达后同一容器原地转真图；skeleton 与 pager 互斥挂同 key 会重播进入动画
                    val hasPagerContent = activePages.isNotEmpty() || pageSeed != null
                    when {
                        error != null && activeIllust == null -> ErrorBox(
                            message = error?.let { stringResource(it.res, *it.args.toTypedArray()) },
                            onRetry = viewModel::load,
                        )
                        // 深链进入（无种子且数据未到）：完整骨架兜底
                        !hasPagerContent -> IllustDetailSkeleton()

                        else -> IllustDetailContent(
                            illust = activeIllust,
                            pages = activePages,
                            ugoiraState = activeUgoira,
                            relatedItems = activeRelated,
                            pagingState = pagingState,
                            onOpenViewer = { onOpenViewer(activeIllust?.id ?: routeIllustId, it) },
                            onOpenUser = onOpenUser,
                            onOpenIllust = onOpenIllust,
                            onSearchTag = onSearchTag,
                            isAuthorFollowed = authorFollowState.isOn,
                            isAuthorFollowing = authorFollowState.inFlight,
                            onToggleFollowAuthor = viewModel::toggleFollowAuthor,
                            isBookmarked = isBookmarked,
                            isBookmarking = isBookmarking,
                            onToggleBookmark = viewModel::toggleBookmark,
                            onDownload = viewModel::download,
                            onOpenComments = { onOpenComments(activeIllust?.id ?: routeIllustId) },
                            expandableIntro = !twoPane,
                            // 详情页操作走底部覆盖栏，标签下不再重复
                            showActionRow = false,
                            modifier = Modifier.fillMaxSize(),
                            seed = pageSeed,
                            heroIllustId = routeIllustId.takeIf { it > 0L },
                            bottomContentPadding = detailBottomPadding,
                            relatedIsLoading = activeIllust != null && related.isLoading,
                            relatedIsLoadingMore = activeIllust != null && related.isLoadingMore,
                            relatedHasMore = activeIllust != null && related.hasMore,
                            relatedError = if (activeIllust != null) related.error else null,
                            onLoadMoreRelated = viewModel::loadMoreRelated,
                            onRetryRelated = viewModel::loadRelated,
                            onToggleRelatedFavorite = viewModel::toggleRelatedFavorite,
                            onOpenBookmarkUsers = { onOpenBookmarkUsers(activeIllust?.id ?: routeIllustId) },
                        )
                    }
                }

                if (hasSwipeSession) {
                    val parentHeroEnabled = LocalHeroMorphEnabled.current
                    HorizontalPager(
                        state = illustPagerState,
                        beyondViewportPageCount = 1,
                        key = { sessionIds[it] },
                        modifier = Modifier.fillMaxSize(),
                    ) { pageIdx ->
                        val pageIllustId = sessionIds[pageIdx]
                        val isActivePage = pageIllustId == routeIllustId
                        val pageSeed = if (pageIllustId == initialRouteId) {
                            initialHeroSeed ?: browseSession?.seeds?.get(pageIllustId)
                        } else {
                            browseSession?.seeds?.get(pageIllustId)
                        }
                        // 仅当前落页挂载 sharedBounds，避免离屏邻页同键竞争或返回误飞
                        CompositionLocalProvider(
                            LocalHeroMorphEnabled provides (parentHeroEnabled && isActivePage),
                        ) {
                            if (isActivePage) {
                                ActiveDetailBody(pageSeed)
                            } else {
                                IllustSwipePreviewPage(
                                    seed = pageSeed,
                                    cachedIllust = viewModel.cachedIllust(pageIllustId),
                                )
                            }
                        }
                    }
                } else {
                    ActiveDetailBody(initialHeroSeed)
                }
            }

            val actionIllust = activeIllust
            if (actionIllust != null) {
                val favoriteTint = MaterialTheme.extendedColors.favorite
                val actions = buildList {
                    add(
                        DetailBottomAction(
                            icon = Icons.Filled.Fullscreen,
                            label = stringResource(R.string.illust_action_fullscreen),
                            accent = SettingAccentViolet,
                            tourTarget = AppTourTarget.ILLUST_ACTION_FULLSCREEN,
                            onClick = { onOpenViewer(actionIllust.id, if (actionIllust.isGif()) 0 else pagingState.currentPage) },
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
                                scaleX = favoriteScale
                                scaleY = favoriteScale
                            },
                            tourTarget = AppTourTarget.ILLUST_ACTION_BOOKMARK,
                            onLongClick = viewModel.bookmarkEditor::open,
                            onClick = viewModel::toggleBookmark,
                        ),
                    )
                    if (seriesId != null) {
                        add(
                            DetailBottomAction(
                                icon = if (seriesWatchlistState.isOn) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
                                label = stringResource(
                                    if (seriesWatchlistState.isOn) R.string.illust_watchlisted else R.string.illust_watchlist,
                                ),
                                active = seriesWatchlistState.isOn,
                                enabled = !seriesWatchlistState.inFlight,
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
                            tourTarget = AppTourTarget.ILLUST_ACTION_DOWNLOAD,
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
                val tourVisible = LocalAppTourRevealState.current?.isVisible == true
                val panelAction = if (tourVisible) null else BottomBarPanelAction(
                    icon = Icons.Filled.MoreVert,
                    labelRes = R.string.illust_quick_actions,
                    enabled = autoHideController.isVisible && !illustPagerState.isScrollInProgress && !menuExpanded,
                ) { enabled, dismiss ->
                    IllustQuickActions(
                        pageCount = activePages.size,
                        currentPage = currentPage,
                        isAnimated = actionIllust.isGif(),
                        reverseImageUrl = reverseImageUrl,
                        enabled = enabled,
                        onSelectPage = pagingState::jumpToPage,
                        onOpenBookmarkSettings = viewModel.bookmarkEditor::open,
                        onDownload = viewModel::download,
                        onDismiss = dismiss,
                    )
                }
                DetailActionBottomBar(
                    actions = actions,
                    visible = autoHideController.isVisible || tourVisible,
                    style = navBarStyle,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    panelAction = panelAction,
                    panelState = panelState,
                )
            }
        }
    }

    BookmarkEditSheet(
        editor = viewModel.bookmarkEditor,
        saving = editorSaving,
        onConfirm = viewModel::saveBookmarkEditor,
    )
}

/** 详情横滑拖动期间邻页轻量预览：复用封面种子或近期缓存，避免未落页前触发动图/历史等副作用。 */
@Composable
private fun IllustSwipePreviewPage(
    seed: HeroSeed?,
    cachedIllust: com.pixiv.api.model.Illust?,
) {
    val previewSeed = seed ?: cachedIllust?.let { ill ->
        val url = ill.image_urls?.large ?: ill.image_urls?.medium ?: ill.image_urls?.square_medium
        val ratio = if (ill.width > 0 && ill.height > 0) ill.width.toFloat() / ill.height.toFloat() else null
        url?.let { HeroSeed(coverUrl = it, aspectRatio = ratio) }
    }
    if (previewSeed == null) {
        IllustDetailSkeleton()
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        PixivImage(
            url = previewSeed.coverUrl.ifBlank { null },
            contentDescription = cachedIllust?.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio((previewSeed.aspectRatio ?: 1.5f).coerceIn(0.4f, 2.5f)),
        )
        IllustInfoSkeleton()
    }
}

