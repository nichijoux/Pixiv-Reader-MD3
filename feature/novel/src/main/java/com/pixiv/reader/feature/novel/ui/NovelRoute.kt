package com.pixiv.reader.feature.novel.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.common.model.toCardData
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.common.model.visibleWatches
import com.pixiv.reader.core.ui.component.card.toSeriesCardData
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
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
    val recentReading by viewModel.recentReading.collectAsStateWithLifecycle()
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenDocument(uri.toString())
    }
    val pane = rememberWorkDetailState()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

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
                NovelChannelPages(readDefault = viewModel::loadDefaultTab, onSelect = viewModel::select, recent = {
                    ContinueReadingLayout(
                        entries = remember(recentReading) {
                            recentReading.map { entry ->
                                ResumeCard(entry, entry.novelId, entry.sourceKey, entry.title, entry.coverUrl,
                                    entry.percentage, entry.chapterOrder)
                            }
                        },
                        onOpenReader = { entry ->
                            if (entry.sourceKey.isEmpty()) onOpenReader(entry.novelId)
                            else onResumeLocal(entry.novelId, entry.sourceKey)
                        },
                        onRemoveEntry = viewModel::removeContinueReading,
                        onClearAll = viewModel::clearContinueReading,
                    )
                }) { channel, current ->
                    when (channel) {
                        NovelChannel.RECOMMEND, NovelChannel.FOLLOW -> NovelFeedTab(
                            channel = channel,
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
    channel: NovelChannel,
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
    val isRecommend = channel == NovelChannel.RECOMMEND
    val pagedState = viewModel.pagedFor(channel).collectAsPagedUiState(current)
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val isRefreshing = channel in refreshing
    val defaultLanguage by viewModel.novelDefaultLanguage.collectAsStateWithLifecycle()
    val filter = LocalContentFilter.current
    val language = if (isRecommend) defaultLanguage else NovelLanguageFilter.ALL
    NovelChannelFeed(
        feed = FeedPage(pagedState, { viewModel.load(channel) }, { viewModel.loadMore(channel) }, isRefreshing),
        onRefresh = { viewModel.load(channel, refresh = true) },
        onRanking = onOpenNovelRanking.takeIf { isRecommend },
        key = { it.id }, scrollToTopKey = scrollToTopKey, filterKey = filter to language,
        visible = if (!filter.isActive && language == NovelLanguageFilter.ALL) null else ({
            filter.accepts(it) && it.matchesLanguageFilter(language)
        }),
    ) { novel ->
        NovelCard(
            novel = novel.toCardData(),
            onClick = { onOpenNovel(novel.id) },
            onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
            onToggleFavorite = { fav -> onToggleFavorite(novel.id, fav) },
            onTagClick = onSearchTag,
            onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun NovelWatchlistTab(
    current: Boolean,
    scrollToTopKey: Int = 0,
    onOpenSeries: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: NovelFeedViewModel,
) {
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val channel = NovelChannel.WATCHLIST
    val infos by viewModel.watchlistInfos.collectAsStateWithLifecycle()
    val page = viewModel.watchlist.collectAsPagedUiState(current)
    val overrides by viewModel.watchStates.collectAsStateWithLifecycle()
    NovelWatchlistFeed(
        page = page.copy(items = page.items.visibleWatches(overrides) { it.id }),
        key = { it.id },
        data = { it.toSeriesCardData(infos[it.id], stringResource(R.string.novel_watchlist_masked)) },
        formatCharacters = { formatCountForNovel(it) },
        isRefreshing = channel in refreshing,
        onRefresh = { viewModel.load(channel, refresh = true) },
        onRetry = { viewModel.load(channel) },
        onLoadMore = { viewModel.loadMore(channel) },
        onOpen = { if (!it.isMasked) onOpenSeries(it.id) },
        onOpenAuthor = { it.user?.id?.let(onOpenUser) },
        scrollToTopKey = scrollToTopKey,
    )
}
