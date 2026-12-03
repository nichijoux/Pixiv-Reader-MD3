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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.toCardData
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 推荐 / 关注页共用列表：三态 + 下拉刷新 + 触底自动加载；[header] 为随滚动的首 item（如排行榜 banner）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelPagedList(
    items: List<Novel>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    emptyText: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    header: (@Composable () -> Unit)? = null,
    scrollToTopKey: Int = 0,
    filter: ((Novel) -> Boolean)? = null,
    filterKey: Any? = null,
    filteredEmptyText: String? = null,
) {
    val listState = rememberLazyListState()
    val contentFilter = LocalContentFilter.current
    val effectiveFilterKey = filterKey to contentFilter
    val hasActiveFilter = filter != null || contentFilter.isActive
    val displayItems = remember(items, effectiveFilterKey) {
        if (!hasActiveFilter) {
            items
        } else {
            items.filter { novel ->
                contentFilter.accepts(novel) && (filter == null || filter(novel))
            }
        }
    }
    // 当前页过滤后全空且仍有下一页时，自动多补拉最多 3 页，减少语种/全局过滤首屏为空的概率
    var autoLoadPages by remember(effectiveFilterKey) { mutableIntStateOf(0) }
    LaunchedEffect(items.size, displayItems.size, hasMore, isLoading, isLoadingMore, error, effectiveFilterKey) {
        if (hasActiveFilter &&
            items.isNotEmpty() &&
            displayItems.isEmpty() &&
            hasMore &&
            !isLoading &&
            !isLoadingMore &&
            error == null &&
            autoLoadPages < MAX_FILTER_AUTO_LOAD_PAGES
        ) {
            autoLoadPages++
            onLoadMore()
        }
    }
    // 回顶信号：首组合只记录 key 不触发，key 变化（当前 tab 被再次点击）才滚回首项
    var lastScrollKey by remember { mutableIntStateOf(scrollToTopKey) }
    LaunchedEffect(scrollToTopKey) {
        if (scrollToTopKey != lastScrollKey) {
            lastScrollKey = scrollToTopKey
            listState.animateScrollToItem(0)
        }
    }
    LazyListPrefetchEffect(
        state = listState,
        itemCount = displayItems.size,
        hasMore = hasMore,
        isLoadingMore = isLoadingMore,
        error = error,
        onLoadMore = onLoadMore,
        headerCount = if (header != null) 1 else 0,
    )

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        when (feedPhase(
            loading = isLoading || isRefreshing,
            hasItems = items.isNotEmpty(),
            hasError = error != null,
        )) {
            // 首载与下拉刷新（reset 会清空 items）共用骨架
            FeedPhase.LOADING -> NovelFeedSkeleton(showBannerHeader = header != null)
            FeedPhase.ERROR -> ErrorBox(
                message = error,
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
                if (displayItems.isEmpty()) {
                    item(key = "filtered_empty") {
                        if (isLoadingMore) {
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
                                    ?: if (contentFilter.isActive && items.isNotEmpty()) {
                                        stringResource(CoreUiR.string.content_filtered_empty)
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
                    items(displayItems, key = { it.id }) { novel ->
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
                loadMoreFooter(
                    hasMore = hasMore,
                    isLoadingMore = isLoadingMore,
                    onLoadMore = onLoadMore,
                    error = error,
                )
            }
        }
    }
}

private const val MAX_FILTER_AUTO_LOAD_PAGES = 3
