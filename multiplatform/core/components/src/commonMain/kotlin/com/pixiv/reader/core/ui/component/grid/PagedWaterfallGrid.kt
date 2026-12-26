package com.pixiv.reader.core.ui.component.grid

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.pixiv.reader.core.ui.component.list.FilteredAutoLoadMoreEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.list.DEFAULT_GRID_PREFETCH_DISTANCE
import com.pixiv.reader.core.ui.component.list.LazyStaggeredGridPrefetchEffect
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.ScrollToTopEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

internal fun canPinchGrid(enabled: Boolean, selecting: Boolean) = enabled && !selecting

/** 手机与平板共用滚动、预取和尾部重试。宿主只提供列表快照、稳定键和卡片。 */
@Composable
fun <T> PagedWaterfallGrid(
    page: PagedUiState<T>,
    key: (T) -> Any,
    columns: StaggeredGridCells,
    contentPadding: PaddingValues,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentType: (T) -> Any? = { null },
    verticalSpacing: Dp = Spacing.sm,
    prefetchDistance: Int = DEFAULT_GRID_PREFETCH_DISTANCE,
    scrollToTopKey: Int = 0,
    pinchEnabled: Boolean = false,
    selecting: Boolean = false,
    filteredCount: Int = 0,
    header: (@Composable () -> Unit)? = null,
    filterKey: Any? = null,
    visible: ((T) -> Boolean)? = null,
    itemContent: @Composable (T, List<T>) -> Unit,
) {
    val rows = remember(page.items, filterKey) {
        if (visible == null) page.items else page.items.filter(visible)
    }
    if (visible != null) FilteredAutoLoadMoreEffect(
        filterKey, page.items.size, rows.size, page.hasMore, page.isLoadingMore, page.error, onLoadMore,
    )
    ScrollToTopEffect(scrollToTopKey) { state.animateScrollToItem(0) }
    LazyStaggeredGridPrefetchEffect(
        state = state,
        itemCount = rows.size,
        hasMore = page.hasMore && !page.isLoading,
        isLoadingMore = page.isLoadingMore,
        error = page.error,
        onLoadMore = onLoadMore,
        headerCount = if (header != null) 1 else 0,
        prefetchDistance = prefetchDistance,
    )
    LazyVerticalStaggeredGrid(
        state = state,
        columns = columns,
        modifier = modifier.fillMaxSize().pinchToToggleCompactCard(canPinchGrid(pinchEnabled, selecting)),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalItemSpacing = verticalSpacing,
    ) {
        if (header != null) {
            item(span = StaggeredGridItemSpan.FullLine, key = "grid_header", contentType = "header") {
                header()
            }
        }
        if (rows.isEmpty() && filteredCount > 0 && !page.isLoadingMore) {
            item(span = StaggeredGridItemSpan.FullLine, key = "filtered_empty", contentType = "empty") {
                EmptyBox(
                    text = stringResource(Res.string.content_filtered_empty),
                    hint = stringResource(Res.string.content_filtered_count_hint, filteredCount),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.xl),
                )
            }
        }
        items(rows, key = key, contentType = contentType) { itemContent(it, rows) }
        loadMoreFooter(
            hasMore = page.hasMore,
            isLoadingMore = page.isLoadingMore,
            onLoadMore = onLoadMore,
            span = StaggeredGridItemSpan.FullLine,
            error = page.error,
            // 自动续页只由可见索引触发，页脚负责手动继续与重试。
            autoLoad = false,
        )
    }
}
