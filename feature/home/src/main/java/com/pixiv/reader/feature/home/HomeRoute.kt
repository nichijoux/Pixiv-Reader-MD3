package com.pixiv.reader.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.detail.SEARCH_BAR_HERO_KEY
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.detail.searchBarHeroBounds
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustrationFeed
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

/**
 * 首页：推荐瀑布流 + 热门标签 + 关注流。
 * [modifier] 是搜索框共享元素修饰（MainShell 在 NavHost 过渡内构造，用于 hero）。
 */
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
    val pane = rememberWorkDetailState()
    // 平板端开启或重看实景引导时收起右栏，避免列表左移让位影响首页聚光灯定位
    LaunchedEffect(tourActive) {
        if (tourActive) pane.close()
    }
    val pagerState = rememberPagerState(initialPage = tab.ordinal, pageCount = { HomeTab.entries.size })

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

    ListDetailScaffold(
        selected = pane.selected,
        onClose = pane::close,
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
        listContent = { detailPaneEnabled ->
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                FeedPager(pagerState, header = { select ->
                    HomeFeedChips(
                        activePage = tab.ordinal,
                        onSelect = { index ->
                            viewModel.selectTab(HomeTab.entries[index])
                            select(index)
                        },
                        trendingTags = trendingTags,
                        tagKey = { it.tag.orEmpty() + it.translated_name.orEmpty() },
                        tagLabel = { it.displayName() },
                        onSearchTag = onSearchTag,
                        modifier = Modifier.heroReturnChrome(),
                    )
                }) { page, current ->
                    val pageTab = HomeTab.entries[page]
                    HomeFeedContent(
                        pageTab = pageTab,
                        current = current,
                        viewModel = viewModel,
                        onOpenIllust = { id ->
                            pane.open(id, WorkPaneKind.ILLUST, detailPaneEnabled, onOpenIllust)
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
        },
        detailPane = {
            pane.Content { target ->
                IllustDetailWithCommentsPane(
                    selectedId = target.id,
                    placeholder = stringResource(R.string.home_pane_placeholder),
                    onOpenUser = onOpenUser,
                    onOpenViewer = onOpenViewer,
                )
            }
        },
    )
}

@Composable
private fun HomeFeedContent(
    pageTab: HomeTab,
    current: Boolean,
    viewModel: HomeViewModel,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    scrollToTopKey: Int = 0,
    onSearchTag: (String) -> Unit = {},
) {
    val state = viewModel.pagedFor(pageTab).collectAsPagedUiState(current)
    val restoredTabs by viewModel.restoredTabs.collectAsStateWithLifecycle()
    val refreshingTabs by viewModel.refreshingTabs.collectAsStateWithLifecycle()
    val isRefreshing = pageTab in refreshingTabs

    IllustrationFeed(
        loading = pageTab !in restoredTabs || state.isLoading,
        hasContent = state.hasContent,
        error = state.error,
        isRefreshing = isRefreshing,
        onRefresh = { viewModel.pullRefresh(pageTab) },
        onRetry = { viewModel.retry(pageTab) },
    ) {
        IllustWaterfallGrid(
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

private fun TrendingTag.displayName(): String = translated_name ?: tag ?: ""
