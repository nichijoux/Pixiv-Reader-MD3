package com.pixiv.reader.feature.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.SEARCH_BAR_HERO_KEY
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.detail.searchBarHeroBounds
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import kotlinx.coroutines.launch

/**
 * 首页：推荐瀑布流 + 热门标签 + 关注流。
 * [modifier] 是搜索框共享元素修饰（MainShell 在 NavHost 过渡内构造，用于 hero）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeRoute(
    onOpenSearch: () -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    modifier: Modifier = Modifier,
    // 主壳「再次点击当前 Tab」回顶信号（计数 key，变化即滚回顶部）
    reselectKey: Int = 0,
    tourActive: Boolean = false,
    searchBarVisible: Boolean = true,
    searchBarHeroEnabled: Boolean = false,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val trendingTags by viewModel.trendingTags.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)
    // 平板详情 pane 的选中 id；手机端不启用恒为 null
    var selectedIllustId by rememberSaveable { mutableStateOf<Long?>(null) }
    // 平板端开启或重看实景引导时收起右栏，避免列表左移让位影响首页聚光灯定位
    LaunchedEffect(tourActive) {
        if (tourActive) selectedIllustId = null
    }
    val pagerState = rememberPagerState(initialPage = tab.ordinal, pageCount = { HomeTab.entries.size })
    val scope = rememberCoroutineScope()

    // 左右滑页与 VM 当前页签双向同步，保证关注流按需首载与状态一致
    LaunchedEffect(pagerState.currentPage) {
        val current = HomeTab.entries[pagerState.currentPage]
        if (current != tab) {
            viewModel.selectTab(current)
        }
    }
    LaunchedEffect(tab) {
        if (pagerState.currentPage != tab.ordinal && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(tab.ordinal)
        }
    }

    // 再次点击底部首页 Tab 仅回顶当前可见子页，避免影响另一页滚动进度
    var lastReselectKey by remember { mutableIntStateOf(reselectKey) }
    var recommendReselectKey by remember { mutableIntStateOf(0) }
    var followReselectKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(reselectKey) {
        if (reselectKey != lastReselectKey) {
            lastReselectKey = reselectKey
            if (pagerState.currentPage == HomeTab.RECOMMEND.ordinal) {
                recommendReselectKey++
            } else {
                followReselectKey++
            }
        }
    }

    Scaffold(
        snackbarHost = { NotificationHost(notificationHost) },
        topBar = {
            HomeTopBar(
                activePage = tab.ordinal,
                onOpenNotifications = onOpenNotifications,
                modifier = Modifier.heroReturnChrome(),
                searchBarVisible = searchBarVisible,
            ) { visibility ->
                HomeSearchBar(
                    onClick = onOpenSearch,
                    modifier = modifier
                        .fillMaxWidth()
                        .searchBarHeroBounds(
                            key = SEARCH_BAR_HERO_KEY,
                            animatedVisibilityScope = visibility,
                            enabled = searchBarHeroEnabled,
                        ),
                )
            }
        },
        modifier = Modifier.fillMaxSize(),
        // Scaffold 不垫高内容（平板导航栏区域留给列表/详情直通）；手机底部导航栏由壳层 bottomBar 承担
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        ListDetailOverlay(
            selected = selectedIllustId,
            onClose = { selectedIllustId = null },
            // 消费已应用的 padding，pane 内 navigationBarsPadding/imePadding 按剩余可见 inset 自适应
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            listContent = { listMax, detailPaneEnabled ->
                AdaptiveContentBox(maxWidth = listMax) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        HomeFeedChips(
                            activePage = tab.ordinal,
                            onSelect = { index ->
                                viewModel.selectTab(HomeTab.entries[index])
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                            trendingTags = trendingTags,
                            tagKey = { it.tag.orEmpty() + it.translated_name.orEmpty() },
                            tagLabel = { it.displayName() },
                            onSearchTag = onSearchTag,
                            modifier = Modifier.heroReturnChrome(),
                        )

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) { page ->
                            val pageTab = HomeTab.entries[page]
                            val pageHeroEnabled = LocalHeroMorphEnabled.current && page == pagerState.currentPage
                            CompositionLocalProvider(LocalHeroMorphEnabled provides pageHeroEnabled) {
                                HomeFeedContent(
                                    pageTab = pageTab,
                                    viewModel = viewModel,
                                    onOpenIllust = { id ->
                                        if (detailPaneEnabled) selectedIllustId = id else onOpenIllust(id)
                                    },
                                    onOpenUser = onOpenUser,
                                    scrollToTopKey = if (pageTab == HomeTab.RECOMMEND) {
                                        recommendReselectKey
                                    } else {
                                        followReselectKey
                                    },
                                    onSearchTag = onSearchTag,
                                )
                            }
                        }
                    }
                }
            },
            detailPane = {
                IllustDetailWithCommentsPane(
                    selectedId = selectedIllustId,
                    placeholder = stringResource(R.string.home_pane_placeholder),
                    onOpenUser = onOpenUser,
                    onOpenViewer = onOpenViewer,
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeFeedContent(
    pageTab: HomeTab,
    viewModel: HomeViewModel,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    scrollToTopKey: Int = 0,
    onSearchTag: (String) -> Unit = {},
) {
    val state = viewModel.pagedFor(pageTab).collectAsPagedUiState()
    val restoredTabs by viewModel.restoredTabs.collectAsStateWithLifecycle()
    val refreshingTabs by viewModel.refreshingTabs.collectAsStateWithLifecycle()
    val isRefreshing = pageTab in refreshingTabs

    RefreshHapticEffect(isRefreshing)

    val phase = feedPhase(
        loading = pageTab !in restoredTabs || state.isLoading,
        hasItems = state.items.isNotEmpty(),
        hasError = state.error != null,
    )

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.pullRefresh(pageTab) },
        modifier = Modifier.fillMaxSize(),
    ) {
        Crossfade(
            targetState = phase,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "homeFeedPhase",
        ) { currentPhase ->
            when (currentPhase) {
                FeedPhase.LOADING -> IllustWaterfallSkeleton()
                FeedPhase.ERROR -> ErrorBox(
                    message = state.error.orEmpty(),
                    onRetry = { viewModel.retry(pageTab) },
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
                // 可滚动 → 空态也能触发下拉刷新
                FeedPhase.EMPTY -> EmptyBox(
                    text = stringResource(R.string.home_empty),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )

                FeedPhase.CONTENT -> IllustWaterfallGrid(
                    illusts = state.items,
                    onItemClick = onOpenIllust,
                    onLoadMore = { viewModel.loadMore(pageTab) },
                    hasMore = state.hasMore,
                    isLoadingMore = state.isLoadingMore,
                    error = state.error,
                    onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
                    onOpenUser = onOpenUser,
                    onTagClick = onSearchTag,
                    scrollToTopKey = scrollToTopKey,
                    pinchToToggleCompactCard = true,
                )
            }
        }
    }
}

private fun TrendingTag.displayName(): String = translated_name ?: tag ?: ""
