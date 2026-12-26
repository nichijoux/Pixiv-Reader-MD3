package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.remember
import com.pixiv.reader.core.ranking.ui.RankingBanner
import com.pixiv.reader.core.ui.component.list.FeedPage
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.card.SeriesCardLayout
import com.pixiv.reader.core.ui.component.card.pixivCardResources
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.FilteredAutoLoadMoreEffect
import com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.ScrollToTopEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun <T> NovelChannelFeed(
    feed: FeedPage<T>,
    onRefresh: () -> Unit,
    onRanking: (() -> Unit)?,
    key: (T) -> Any,
    scrollToTopKey: Int = 0,
    listState: LazyListState = rememberLazyListState(),
    filterKey: Any? = null,
    visible: ((T) -> Boolean)? = null,
    itemContent: @Composable (T) -> Unit,
) {
    val page = feed.state
    val items = remember(page.items, filterKey) {
        if (visible == null) page.items else page.items.filter(visible)
    }
    RefreshHapticEffect(feed.refreshing)
    NovelFeedLayout(
        page = page.copy(items = items), rawCount = page.items.size,
        filterKey = filterKey, contentFilterActive = visible != null,
        emptyText = stringResource(if (onRanking == null) Res.string.novel_follow_empty else Res.string.novel_feed_empty),
        filteredEmptyText = stringResource(Res.string.novel_ranking_filter_empty),
        isRefreshing = feed.refreshing, onRefresh = onRefresh, onRetry = feed.retry, onLoadMore = feed.more,
        header = if (onRanking == null) null else ({
            RankingBanner(
                title = stringResource(Res.string.novel_ranking_title),
                desc = stringResource(Res.string.novel_ranking_banner_desc), onClick = onRanking,
            )
        }),
        scrollToTopKey = scrollToTopKey, key = key, listState = listState, itemContent = itemContent,
    )
}

/** 推荐和关注列表共用首载、过滤补页与刷新状态。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> NovelFeedLayout(
    page: PagedUiState<T>,
    rawCount: Int,
    filterKey: Any?,
    emptyText: String,
    filteredEmptyText: String?,
    contentFilterActive: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    header: (@Composable () -> Unit)?,
    scrollToTopKey: Int,
    key: (T) -> Any,
    listState: LazyListState = rememberLazyListState(),
    itemContent: @Composable (T) -> Unit,
) {
    FilteredAutoLoadMoreEffect(
        filterKey, rawCount, page.items.size, page.hasMore, page.isLoading || page.isLoadingMore, page.error, onLoadMore,
    )
    ScrollToTopEffect(scrollToTopKey) { listState.animateScrollToItem(0) }
    LazyListPrefetchEffect(
        state = listState,
        itemCount = page.items.size,
        hasMore = page.hasMore,
        isLoadingMore = page.isLoadingMore,
        error = page.error,
        onLoadMore = onLoadMore,
        headerCount = if (header != null) 1 else 0,
    )

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        when (feedPhase(
            loading = page.isLoading || isRefreshing,
            hasItems = rawCount > 0 || (page.hasMore && !page.isLoading && !isRefreshing),
            hasError = page.error != null,
        )) {
            // 首载与下拉刷新（reset 会清空 items）共用骨架
            FeedPhase.LOADING -> NovelFeedSkeleton(showBannerHeader = header != null)
            FeedPhase.ERROR -> ErrorBox(
                message = page.error,
                onRetry = onRetry,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
            FeedPhase.EMPTY -> EmptyBox(emptyText, modifier = Modifier.verticalScroll(rememberScrollState()))
            FeedPhase.CONTENT -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // 沉浸式底部：尾部额外避开系统导航栏（手机端 inset 已被壳层消费，补 0）
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.lg,
                    bottom = Spacing.lg + LocalNavBarBottomPadding.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                if (header != null) {
                    item(key = "list_header") { header() }
                }
                if (page.items.isEmpty()) {
                    item(key = "filtered_empty") {
                        if (page.isLoadingMore) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.xl),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingIndicator()
                            }
                        } else {
                            EmptyBox(
                                text = filteredEmptyText
                                    ?: if (contentFilterActive && rawCount > 0) {
                                        stringResource(Res.string.content_filtered_empty)
                                    } else {
                                        emptyText
                                    },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.xl),
                            )
                        }
                    }
                } else {
                    items(page.items, key = key) { itemContent(it) }
                }
                loadMoreFooter(
                    hasMore = page.hasMore,
                    isLoadingMore = page.isLoadingMore,
                    onLoadMore = onLoadMore,
                    error = page.error,
                    autoLoad = page.items.isNotEmpty(),
                )
            }
        }
    }
}

@Composable
fun <T> NovelWatchlistFeed(
    page: PagedUiState<T>,
    key: (T) -> Long,
    data: @Composable (T) -> SeriesCardData,
    formatCharacters: (Int) -> String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (T) -> Unit,
    onOpenAuthor: (T) -> Unit,
    scrollToTopKey: Int = 0,
    listState: LazyListState = rememberLazyListState(),
) {
    RefreshHapticEffect(isRefreshing)
    NovelFeedLayout(
        page = page,
        rawCount = page.items.size,
        filterKey = null,
        emptyText = stringResource(Res.string.novel_watchlist_empty),
        filteredEmptyText = null,
        contentFilterActive = false,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        onRetry = onRetry,
        onLoadMore = onLoadMore,
        header = null,
        scrollToTopKey = scrollToTopKey,
        listState = listState,
        key = key,
    ) { series ->
        SeriesCardLayout(
            data = data(series),
            formatCharacters = formatCharacters,
            onClick = { onOpen(series) },
            resources = pixivCardResources,
            onOpenAuthor = { onOpenAuthor(series) },
        )
    }
}
