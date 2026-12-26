package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.grid.PagedWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.rememberWaterfallGridCells
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.feature.novel.ui.NovelFeedSkeleton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun <T> PagedUserColumn(
    paged: PagedUiState<T>,
    emptyTextRes: UiStringId,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    itemKey: (Int, T) -> Any,
    loadMoreKey: String = "load_more",
    itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
    PagedFeedLayout(
        state = paged,
        emptyText = stringResource(emptyTextRes),
        onRetry = onRetry,
    ) { state ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // Scaffold 已不垫内容，尾部需自行避开系统导航栏
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.xs,
                bottom = Spacing.xl + LocalNavBarBottomPadding.current +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            itemsIndexed(state.items, key = itemKey) { _, item ->
                itemContent(item)
            }
            loadMoreFooter(
                hasMore = state.hasMore,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = onLoadMore,
                error = state.error,
                key = loadMoreKey,
            )
        }
    }
}

/** 本地静态列表和可继续翻页的列表使用相同的空态、网格过滤、回顶与卡片间距。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> WorkFeed(
    page: PagedUiState<T>,
    key: (T) -> Any,
    images: Boolean,
    novels: Boolean = false,
    modifier: Modifier = Modifier,
    grid: LazyStaggeredGridState? = null,
    list: LazyListState? = null,
    empty: (@Composable (Modifier) -> Unit)? = null,
    onLoadMore: () -> Unit = {},
    onRetry: () -> Unit = {},
    refresh: (() -> Unit)? = null,
    refreshing: Boolean = false,
    pinch: Boolean = false,
    compactHeader: Boolean = false,
    contentType: (T) -> Any? = { null },
    filterKey: Any? = null,
    visible: ((T) -> Boolean)? = null,
    card: @Composable (T, List<T>, Modifier) -> Unit,
) {
    @Composable
    fun Content() {
        if (!page.hasContent && empty != null) {
            val scroll = if (refresh == null) Modifier else Modifier.verticalScroll(rememberScrollState())
            when {
                page.error != null -> ErrorBox(null, onRetry, scroll)
                !page.isLoading -> empty(scroll)
                images -> IllustWaterfallSkeleton(minColumnWidth = 160.dp)
                novels -> NovelFeedSkeleton(showBannerHeader = false)
                else -> LoadingBox()
            }
            return
        }
        val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (images) {
            PagedWaterfallGrid(
                page = page, key = key, contentType = contentType, state = grid ?: rememberLazyStaggeredGridState(),
                columns = rememberWaterfallGridCells(160.dp),
                contentPadding = PaddingValues(Spacing.md, Spacing.sm, Spacing.md, Spacing.xl + LocalNavBarBottomPadding.current + inset),
                onLoadMore = onLoadMore, pinchEnabled = pinch, prefetchDistance = 8,
                filteredCount = if (visible == null) 0 else page.items.size, visible = visible, filterKey = filterKey,
            ) { item, rows -> card(item, rows, Modifier) }
        } else {
            val motion = MaterialTheme.motionScheme
            val bottom = if (refresh == null) inset else LocalNavBarBottomPadding.current
            LazyColumn(
                state = list ?: rememberLazyListState(), modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(Spacing.lg, if (compactHeader) Spacing.sm else Spacing.lg, Spacing.lg, Spacing.lg + bottom),
                verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                items(page.items, key = key, contentType = contentType) { item ->
                    card(item, page.items, animateFeedItem(Modifier, motion))
                }
                loadMoreFooter(page.hasMore, page.isLoadingMore, onLoadMore, error = page.error)
            }
        }
    }

    if (refresh == null) Box(modifier.fillMaxSize()) { Content() }
    else {
        RefreshHapticEffect(refreshing)
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = modifier.fillMaxSize()) { Content() }
    }
}
