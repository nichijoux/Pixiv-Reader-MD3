package com.pixiv.reader.core.ui.component.list

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.grid.PagedWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.rememberWaterfallGridCells
import com.pixiv.reader.core.ui.component.input.PageSelection
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

typealias ResultCard<T> = @Composable (T, List<T>, Modifier, selected: Boolean, toggle: (() -> Unit)?) -> Unit

@Composable
fun <T> SelectableResults(
    paged: PagedUiState<T>,
    images: Boolean,
    books: Boolean,
    bookmark: Boolean,
    idOf: (T) -> Long,
    selection: PageSelection<Long>?,
    itemFilter: ((T) -> Boolean)?,
    grid: LazyStaggeredGridState?,
    list: LazyListState?,
    pinch: Boolean,
    onLoadMore: () -> Unit,
    itemContent: ResultCard<T>,
) {
    val (items, _, isLoadingMore, hasMore, error) = paged
    @Composable
    fun Card(row: T, rows: List<T>, modifier: Modifier = Modifier) {
        val id = idOf(row)
        val checked = if (selection == null) false else remember(selection, id) {
            derivedStateOf { id in selection.keys }
        }.value
        itemContent(row, rows, modifier, checked, selection?.let { { it.toggle(id) } })
    }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalNavBarBottomPadding.current
    if (images) {
        PagedWaterfallGrid(
            page = paged, key = idOf, columns = rememberWaterfallGridCells(160.dp),
            contentPadding = PaddingValues(Spacing.md, if (bookmark) Spacing.xs else Spacing.sm, Spacing.md, Spacing.xl + navBarBottom),
            state = grid ?: rememberLazyStaggeredGridState(), pinchEnabled = pinch,
            filteredCount = if (itemFilter != null) items.size else 0, filterKey = itemFilter, visible = itemFilter,
            selecting = selection != null, onLoadMore = onLoadMore,
        ) { item, rows -> Card(item, rows) }
        return
    }
    val visible = remember(items, itemFilter) {
        if (itemFilter == null) items else items.filter(itemFilter)
    }
    if (bookmark && visible.isEmpty() && hasMore) {
        LoadMoreItem(isLoadingMore, onLoadMore, error = error, itemCount = items.size, autoContinueWhenEmpty = true)
        return
    }
    val listState = list ?: rememberLazyListState()
    LazyListPrefetchEffect(listState, visible.size, hasMore, isLoadingMore, error, onLoadMore)
    val motion = MaterialTheme.motionScheme
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = if (books) Spacing.xs else Spacing.lg,
            end = Spacing.lg,
            bottom = (if (books) Spacing.xl else Spacing.lg) + navBarBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        if (visible.isEmpty() && items.isNotEmpty() && !isLoadingMore) {
            item(key = "filtered_empty") {
                EmptyBox(
                    text = stringResource(Res.string.content_filtered_empty),
                    hint = stringResource(Res.string.content_filtered_count_hint, items.size),
                )
            }
        }
        // 缺少用户字段的预览及重复项仍保留独立键。
        itemsIndexed(visible, key = { index, item -> if (bookmark) idOf(item) else "${idOf(item)}_$index" }) { _, item ->
            Card(item, visible, if (bookmark) animateFeedItem(Modifier, motion) else Modifier)
        }
        loadMoreFooter(hasMore, isLoadingMore, onLoadMore, error)
    }
}
