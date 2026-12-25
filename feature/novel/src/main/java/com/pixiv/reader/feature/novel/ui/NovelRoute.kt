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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ranking.ui.RankingBanner
import com.pixiv.reader.core.ui.component.card.toSeriesCardData
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.FeedPager
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.feature.novel.R
import com.pixiv.reader.feature.novel.state.NovelFeedViewModel
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel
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
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val recentReading by viewModel.recentReading.collectAsStateWithLifecycle()
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenDocument(uri.toString())
    }
    // Master-Detail：选中小说 / 系列 id（互斥；手机端不启用 pane，恒为 null）
    var selectedNovelId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedSeriesId by rememberSaveable { mutableStateOf<Long?>(null) }
    // pane 间互跳返回栈（"N:小说"/"S:系列"）：每次互跳压栈当前选中，返回键逐级还原，
    // 栈空才关闭 pane；否则互跳链会被返回键一步清空
    var paneHistory by rememberSaveable { mutableStateOf(listOf<String>()) }
    val closePane = {
        selectedNovelId = null
        selectedSeriesId = null
        paneHistory = emptyList()
    }
    // 互跳前压栈当前选中（调用方先 push 再切换目标）
    val pushPaneHistory = {
        val current = selectedNovelId?.let { "N:$it" } ?: selectedSeriesId?.let { "S:$it" }
        if (current != null) paneHistory = paneHistory + current
    }
    // 返回键：栈空则关闭 pane
    val popPaneOrClose = {
        val last = paneHistory.lastOrNull()
        if (last == null) {
            closePane()
        } else {
            paneHistory = paneHistory.dropLast(1)
            selectedNovelId = null
            selectedSeriesId = null
            when (last.substringBefore(":")) {
                "N" -> selectedNovelId = last.substringAfter(":").toLongOrNull()
                "S" -> selectedSeriesId = last.substringAfter(":").toLongOrNull()
            }
        }
    }

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    // 首帧定位默认页（进程重建回偏好页；旋转保留当前页）
    var defaultTabApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!defaultTabApplied) {
            defaultTabApplied = true
            pagerState.scrollToPage(viewModel.loadDefaultTab().value.coerceIn(0, 1))
        }
    }

    // 首次进入才加载（数据已驻留则不重复请求）
    LaunchedEffect(pagerState.currentPage) {
        when (pagerState.currentPage) {
            1 -> viewModel.ensureFollowLoaded()
            2 -> viewModel.ensureWatchlistLoaded()
        }
    }

    ListDetailScaffold(
        selected = selectedNovelId ?: selectedSeriesId,
        onClose = closePane,
        // 返回键沿 pane 互跳链逐级回退，栈空才关闭
        onBack = popPaneOrClose,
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
                val openNovelInPaneOrRoute: (Long) -> Unit = { id ->
                    if (detailPaneEnabled) {
                        closePane()
                        selectedNovelId = id
                    } else onOpenNovel(id)
                }
                val openSeriesInPaneOrRoute: (Long) -> Unit = { id ->
                    if (detailPaneEnabled) {
                        closePane()
                        selectedSeriesId = id
                    } else onOpenSeries(id)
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
                }) { page, _ ->
                    when (page) {
                        0, 1 -> NovelFeedTab(
                            kind = if (page == 0) NovelFeedTabKind.RECOMMEND else NovelFeedTabKind.FOLLOW,
                            scrollToTopKey = reselectKey,
                            onOpenNovelRanking = onOpenNovelRanking,
                            onOpenNovel = openNovelInPaneOrRoute,
                            onOpenUser = onOpenUser,
                            onSearchTag = onSearchTag,
                            onOpenSeries = openSeriesInPaneOrRoute,
                            onToggleFavorite = viewModel::toggleNovelFavorite,
                            viewModel = viewModel,
                        )
                        else -> NovelWatchlistTab(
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
            // 退场滑出期间保留最后一次选中项，防止关闭瞬间切到空白/占位页
            var lastNovelId by remember { mutableStateOf(selectedNovelId) }
            var lastSeriesId by remember { mutableStateOf(selectedSeriesId) }
            if (selectedNovelId != null || selectedSeriesId != null) {
                lastNovelId = selectedNovelId
                lastSeriesId = selectedSeriesId
            }
            when {
                lastNovelId != null -> NovelDetailPane(
                    selectedId = lastNovelId,
                    placeholder = stringResource(R.string.novel_ranking_preview_placeholder),
                    onOpenReader = onOpenReader,
                    onOpenUser = onOpenUser,
                    onSearchTag = onSearchTag,
                    // 「查看完整系列」：pane 启用则压栈当前选中并切到系列 pane
                    onOpenSeries = { id ->
                        pushPaneHistory()
                        selectedNovelId = null
                        selectedSeriesId = id
                    },
                    commentVm = commentVm,
                    viewModel = detailVm,
                )
                else -> {
                    // 与本模块 NovelSeriesPane 直连（无槽位），分册点击切回小说 pane
                    val seriesVm: NovelSeriesViewModel = hiltViewModel()
                    NovelSeriesPane(
                        selectedId = lastSeriesId,
                        placeholder = stringResource(R.string.novel_series_pane_placeholder),
                        onOpenNovel = { id ->
                            pushPaneHistory()
                            selectedSeriesId = null
                            selectedNovelId = id
                        },
                        // 分册卡系列标题：压栈后原地切换系列（返回键可回退）
                        onOpenSeries = { id ->
                            pushPaneHistory()
                            selectedSeriesId = id
                        },
                        onOpenUser = onOpenUser,
                        onOpenCover = onOpenCover,
                        onSearchTag = onSearchTag,
                        viewModel = seriesVm,
                    )
                }
            }
        },
    )
}

private enum class NovelFeedTabKind { RECOMMEND, FOLLOW }

/**
 * 推荐 / 关注共用 tab，按 [kind] 收敛数据源、刷新/重试/加载更多回调、空态文案差异
 * （推荐页列表头额外有排行榜入口 banner）。
 */
@Composable
private fun NovelFeedTab(
    kind: NovelFeedTabKind,
    scrollToTopKey: Int = 0,
    onOpenNovelRanking: () -> Unit = {},
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    viewModel: NovelFeedViewModel,
) {
    val paged = when (kind) {
        NovelFeedTabKind.RECOMMEND -> viewModel.feed
        NovelFeedTabKind.FOLLOW -> viewModel.follow
    }
    val refreshingState = when (kind) {
        NovelFeedTabKind.RECOMMEND -> viewModel.isRefreshing
        NovelFeedTabKind.FOLLOW -> viewModel.isFollowRefreshing
    }
    val pagedState = paged.collectAsPagedUiState()
    val isRefreshing by refreshingState.collectAsStateWithLifecycle()
    val defaultLanguage by viewModel.novelDefaultLanguage.collectAsStateWithLifecycle()
    val isRecommend = kind == NovelFeedTabKind.RECOMMEND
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
    scrollToTopKey: Int = 0,
    onOpenSeries: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: NovelFeedViewModel,
) {
    val isRefreshing by viewModel.isWatchlistRefreshing.collectAsStateWithLifecycle()
    val infos by viewModel.watchlistInfos.collectAsStateWithLifecycle()
    val page = viewModel.watchlist.collectAsPagedUiState()
    val overrides by viewModel.watchStates.collectAsStateWithLifecycle()
    NovelWatchlistFeed(
        page = page.copy(items = page.items.filter { overrides[it.id]?.isOn != false }),
        key = { it.id },
        data = { it.toSeriesCardData(infos[it.id], stringResource(R.string.novel_watchlist_masked)) },
        formatCharacters = { formatCountForNovel(it) },
        isRefreshing = isRefreshing,
        onRefresh = viewModel::pullRefreshWatchlist,
        onRetry = viewModel::refreshWatchlist,
        onLoadMore = viewModel::loadMoreWatchlist,
        onOpen = { onOpenSeries(it.id) },
        onOpenAuthor = { it.user?.id?.let(onOpenUser) },
        scrollToTopKey = scrollToTopKey,
    )
}
