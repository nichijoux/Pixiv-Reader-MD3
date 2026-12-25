package com.pixiv.reader.feature.novel.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ranking.ui.RankingBanner
import com.pixiv.reader.core.common.model.visibleWatches
import com.pixiv.reader.core.ui.component.card.toSeriesCardData
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.state.NovelFeedViewModel
import com.pixiv.reader.feature.novel.state.matchesLanguageFilter

/**
 * 小说 Tab：推荐 / 关注 / 追更 三段页签 + 推荐页排行榜入口 banner。
 * 三流各自独立 PagedState（数据驻留 VM），关注/追更首次进入才加载；初始页由「我的-浏览设置-小说默认页」决定。
 */
@Composable
fun NovelRoute(
    reselectKey: Int = 0,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenNovelRanking: () -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenReader: (Long) -> Unit,
    onResumeLocal: (Long, String) -> Unit,
    onOpenDocument: (String) -> Unit,
    onOpenCover: (String) -> Unit,
    viewModel: NovelFeedViewModel = hiltViewModel(),
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { NovelChannel.entries.size })
    val recentReading by viewModel.recentReading.collectAsStateWithLifecycle()
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenDocument(uri.toString())
    }
    val pane = rememberWorkDetailState()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    // 等待偏好定位，避免默认关注时多拉一次推荐。已保存的页签优先。
    var defaultTabApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!defaultTabApplied) {
            pagerState.scrollToPage(viewModel.loadDefaultTab().ordinal)
            defaultTabApplied = true
        }
    }

    LaunchedEffect(defaultTabApplied, pagerState.currentPage) {
        if (defaultTabApplied) viewModel.select(NovelChannel.entries[pagerState.currentPage])
    }

    ListDetailScaffold(
        selected = pane.selected,
        onClose = pane::close,
        // 返回键沿 pane 互跳链逐级回退，栈空才关闭
        onBack = pane::back,
        snackbarHost = {
            // 沉浸式底部（contentWindowInsets=0）后 Scaffold 不再自动避开导航栏，通知条需自行避让；
            // 手机端导航栏 inset 已被壳层消费，此处补 0，无双重避让
            NotificationHost(
                notificationHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            NovelTopBar(
                onOpenDocument = {
                    openDocument.launch(
                        arrayOf("text/plain", "text/markdown", "text/x-markdown", "application/epub+zip", "application/octet-stream"),
                    )
                },
                onOpenNovelRanking = onOpenNovelRanking,
                modifier = Modifier.heroReturnChrome(),
            )
        },
        listContent = { detailPaneEnabled ->
            Column(modifier = Modifier.fillMaxSize()) {
                val openNovelInPaneOrRoute: (Long) -> Unit = {
                    pane.open(it, WorkPaneKind.NOVEL, detailPaneEnabled, onOpenNovel)
                }
                val openSeriesInPaneOrRoute: (Long) -> Unit = {
                    pane.open(it, WorkPaneKind.SERIES, detailPaneEnabled, onOpenSeries)
                }
                FeedPager(pagerState, header = { select ->
                    NovelTabs(
                        activePage = pagerState.currentPage,
                        onSelect = select,
                        modifier = Modifier.heroReturnChrome(),
                    )
                    ContinueReadingSection(
                        entries = recentReading,
                        onOpenReader = { entry ->
                            if (entry.sourceKey.isEmpty()) onOpenReader(entry.novelId)
                            else onResumeLocal(entry.novelId, entry.sourceKey)
                        },
                        onRemoveEntry = viewModel::removeContinueReading,
                        onClearAll = viewModel::clearContinueReading,
                    )
                }) { page, current ->
                    when (val channel = NovelChannel.entries[page]) {
                        NovelChannel.RECOMMEND, NovelChannel.FOLLOW -> NovelFeedTab(
                            isRecommend = channel == NovelChannel.RECOMMEND,
                            current = current,
                            scrollToTopKey = reselectKey,
                            onOpenNovelRanking = onOpenNovelRanking,
                            onOpenNovel = openNovelInPaneOrRoute,
                            onOpenUser = onOpenUser,
                            onSearchTag = onSearchTag,
                            onOpenSeries = openSeriesInPaneOrRoute,
                            onToggleFavorite = viewModel::toggleNovelFavorite,
                            viewModel = viewModel,
                        )
                        NovelChannel.WATCHLIST -> NovelWatchlistTab(
                            current = current,
                            scrollToTopKey = reselectKey,
                            onOpenSeries = openSeriesInPaneOrRoute,
                            onOpenUser = onOpenUser,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        },
        detailPane = {
            // 同一 backstack entry 作用域
            val detailVm: NovelViewModel = hiltViewModel()
            val commentVm: CommentListViewModel = hiltViewModel()
            pane.Content { target ->
                if (target.isNovel) {
                    NovelDetailPane(
                        selectedId = target.id,
                        placeholder = stringResource(R.string.novel_ranking_preview_placeholder),
                        onOpenReader = onOpenReader,
                        onOpenUser = onOpenUser,
                        onSearchTag = onSearchTag,
                        onOpenSeries = { pane.push(it, WorkPaneKind.SERIES) },
                        commentVm = commentVm,
                        viewModel = detailVm,
                    )
                } else {
                    NovelSeriesPane(
                        selectedId = target.id,
                        placeholder = stringResource(R.string.novel_series_pane_placeholder),
                        onOpenNovel = { pane.push(it, WorkPaneKind.NOVEL) },
                        onOpenSeries = { pane.push(it, WorkPaneKind.SERIES) },
                        onOpenUser = onOpenUser,
                        onOpenCover = onOpenCover,
                        onSearchTag = onSearchTag,
                        viewModel = hiltViewModel(),
                    )
                }
            }
        },
    )
}

@Composable
private fun NovelFeedTab(
    isRecommend: Boolean,
    current: Boolean,
    scrollToTopKey: Int = 0,
    onOpenNovelRanking: () -> Unit = {},
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    viewModel: NovelFeedViewModel,
) {
    val paged = if (isRecommend) viewModel.feed else viewModel.follow
    val refreshingState = if (isRecommend) viewModel.isRefreshing else viewModel.isFollowRefreshing
    val pagedState = paged.collectAsPagedUiState(current)
    val isRefreshing by refreshingState.collectAsStateWithLifecycle()
    val defaultLanguage by viewModel.novelDefaultLanguage.collectAsStateWithLifecycle()
    val activeFilter: ((com.pixiv.api.model.Novel) -> Boolean)? =
        if (isRecommend && defaultLanguage != NovelLanguageFilter.ALL) {
            { novel -> novel.matchesLanguageFilter(defaultLanguage) }
        } else {
            null
        }
    val header: (@Composable () -> Unit)? = if (isRecommend) {
        {
            RankingBanner(
                title = stringResource(R.string.novel_ranking_title),
                desc = stringResource(R.string.novel_ranking_banner_desc),
                onClick = onOpenNovelRanking,
            )
        }
    } else {
        null
    }

    NovelPagedList(
        items = pagedState.items,
        isLoading = pagedState.isLoading,
        isLoadingMore = pagedState.isLoadingMore,
        hasMore = pagedState.hasMore,
        error = pagedState.error,
        emptyText = stringResource(if (isRecommend) R.string.novel_feed_empty else R.string.novel_follow_empty),
        isRefreshing = isRefreshing,
        onRefresh = if (isRecommend) viewModel::pullRefresh else viewModel::pullRefreshFollow,
        onRetry = if (isRecommend) viewModel::refresh else viewModel::refreshFollow,
        onLoadMore = if (isRecommend) viewModel::loadMore else viewModel::loadMoreFollow,
        onOpenNovel = onOpenNovel,
        onOpenUser = onOpenUser,
        onSearchTag = onSearchTag,
        onOpenSeries = onOpenSeries,
        onToggleFavorite = onToggleFavorite,
        scrollToTopKey = scrollToTopKey,
        header = header,
        filter = activeFilter,
        filterKey = if (isRecommend) defaultLanguage else null,
        filteredEmptyText = stringResource(R.string.novel_ranking_filter_empty),
    )
}

@Composable
private fun NovelWatchlistTab(
    current: Boolean,
    scrollToTopKey: Int = 0,
    onOpenSeries: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: NovelFeedViewModel,
) {
    val isRefreshing by viewModel.isWatchlistRefreshing.collectAsStateWithLifecycle()
    val infos by viewModel.watchlistInfos.collectAsStateWithLifecycle()
    val page = viewModel.watchlist.collectAsPagedUiState(current)
    val overrides by viewModel.watchStates.collectAsStateWithLifecycle()
    NovelWatchlistFeed(
        page = page.copy(items = page.items.visibleWatches(overrides) { it.id }),
        key = { it.id },
        data = { it.toSeriesCardData(infos[it.id], stringResource(R.string.novel_watchlist_masked)) },
        formatCharacters = { formatCountForNovel(it) },
        isRefreshing = isRefreshing,
        onRefresh = viewModel::pullRefreshWatchlist,
        onRetry = viewModel::refreshWatchlist,
        onLoadMore = viewModel::loadMoreWatchlist,
        onOpen = { if (!it.isMasked) onOpenSeries(it.id) },
        onOpenAuthor = { it.user?.id?.let(onOpenUser) },
        scrollToTopKey = scrollToTopKey,
    )
}
