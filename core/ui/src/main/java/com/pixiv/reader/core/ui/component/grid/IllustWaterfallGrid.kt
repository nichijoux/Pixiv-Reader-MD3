package com.pixiv.reader.core.ui.component.grid

import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.list.FilteredAutoLoadMoreEffect
import com.pixiv.reader.core.ui.component.list.LazyStaggeredGridPrefetchEffect
import com.pixiv.reader.core.ui.component.list.ScrollToTopEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.theme.Spacing

/** 仅在作品缺少宽高数据时作为瀑布流封面回退高度。 */
private val CoverHeights = listOf(150.dp, 120.dp, 180.dp, 140.dp, 130.dp, 160.dp)
private const val MAX_FILTER_AUTO_LOAD_PAGES = 3

/**
 * 自适应列数插画瀑布流（[illusts] 需含 width/height 否则封面按回退高度裁切）；
 * [scrollToTopKey] 仅在相对上次组合变化时滚回首项（首次组合不触发）。
 * 自动应用全局内容过滤（[LocalContentFilter]），并在点击进入全屏详情时发布横滑会话。
 */
@Composable
fun IllustWaterfallGrid(
    illusts: List<Illust>,
    onItemClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    modifier: Modifier = Modifier,
    error: String? = null,
    contentPadding: PaddingValues = PaddingValues(
        start = Spacing.md,
        end = Spacing.md,
        top = Spacing.sm,
        bottom = Spacing.xl + LocalNavBarBottomPadding.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    ),
    minColumnWidth: Dp = 160.dp,
    onToggleFavorite: ((Long, Boolean) -> Unit)? = null,
    onOpenUser: ((Long) -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    ugoiraLoader: UgoiraLoader? = null,
    header: (@Composable () -> Unit)? = null,
    scrollToTopKey: Int = 0,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
    pinchToToggleCompactCard: Boolean = false,
    onBookmarkUnknown: ((Long) -> Unit)? = null,
) {
    val contentFilter = LocalContentFilter.current
    val visibleIllusts = remember(illusts, contentFilter) {
        if (!contentFilter.isActive) illusts else illusts.filter { contentFilter.accepts(it) }
    }
    FilteredAutoLoadMoreEffect(
        contentFilter = contentFilter,
        rawCount = illusts.size,
        visibleCount = visibleIllusts.size,
        hasMore = hasMore,
        isLoadingMore = isLoadingMore,
        error = error,
        onLoadMore = onLoadMore,
        maxPages = MAX_FILTER_AUTO_LOAD_PAGES,
    )

    val gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState()
    ScrollToTopEffect(scrollToTopKey) { gridState.animateScrollToItem(0) }
    // 距底部 8 项时提前静默拉取下一页数据，避免滑到最底撞墙等待
    LazyStaggeredGridPrefetchEffect(
        state = gridState,
        itemCount = visibleIllusts.size,
        hasMore = hasMore,
        isLoadingMore = isLoadingMore,
        error = error,
        onLoadMore = onLoadMore,
        headerCount = if (header != null) 1 else 0,
    )
    LazyVerticalStaggeredGrid(
        state = gridState,
        columns = rememberWaterfallGridCells(minColumnWidth),
        modifier = modifier
            .fillMaxSize()
            .pinchToToggleCompactCard(enabled = pinchToToggleCompactCard && !selectionMode),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalItemSpacing = Spacing.sm,
    ) {
        if (header != null) {
            item(span = StaggeredGridItemSpan.FullLine, key = "grid_header", contentType = "header") {
                header()
            }
        }
        if (visibleIllusts.isEmpty() && illusts.isNotEmpty() && contentFilter.isActive && !isLoadingMore) {
            item(span = StaggeredGridItemSpan.FullLine, key = "filtered_empty", contentType = "empty") {
                EmptyBox(
                    text = stringResource(R.string.content_filtered_empty),
                    hint = stringResource(R.string.content_filtered_count_hint, illusts.size),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.xl),
                )
            }
        }
        items(
            items = visibleIllusts,
            key = { it.id },
            contentType = { if (it.isGif()) "ugoira" else "illust" },
        ) { illust ->
            // 用 mod 避免负 ID 取余产生负数索引越界
            val coverHeight: Dp = CoverHeights[illust.id.mod(CoverHeights.size)]
            IllustCard(
                illust = illust,
                onClick = {
                    IllustBrowseSessionStore.publish(visibleIllusts, illust.id)
                    onItemClick(illust.id)
                },
                coverHeight = coverHeight,
                onToggleFavorite = onToggleFavorite?.let { cb -> { fav -> cb(illust.id, fav) } },
                onBookmarkUnknown = onBookmarkUnknown?.let { cb -> { cb(illust.id) } },
                onOpenAuthor = onOpenUser?.let { cb ->
                    { illust.user?.id?.let(cb); }
                } ?: {},
                onTagClick = onTagClick,
                ugoiraLoader = ugoiraLoader,
                selectionMode = selectionMode,
                selected = illust.id in selectedIds,
                onToggleSelect = onToggleSelect?.let { cb -> { cb(illust.id) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        loadMoreFooter(
            hasMore = hasMore,
            isLoadingMore = isLoadingMore,
            onLoadMore = onLoadMore,
            span = StaggeredGridItemSpan.FullLine,
            error = error,
        )
    }
}
