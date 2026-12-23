package com.pixiv.reader.feature.discover.ui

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.state.TabLoadPhase
import com.pixiv.reader.feature.discover.state.TabSearchStatus
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun <T> SearchPagedSection(
    paged: PagedUiState<T>,
    status: TabSearchStatus,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    skeleton: @Composable () -> Unit,
    hasActiveFilters: Boolean = false,
    onClearFilters: (() -> Unit)? = null,
    content: @Composable (items: List<T>, hasMore: Boolean, isLoadingMore: Boolean, error: String?) -> Unit,
) {
    val (items, isLoading, isLoadingMore, hasMore, error) = paged

    // 未初始化或首载中一律展示骨架，彻底隔离空态误闪
    val waitingInitial = status.phase == TabLoadPhase.IDLE || status.phase == TabLoadPhase.LOADING
    when {
        (waitingInitial || isLoading || isLoadingMore) && items.isEmpty() -> skeleton()
        (status.phase == TabLoadPhase.ERROR || error != null) && items.isEmpty() -> ErrorBox(
            message = error.orEmpty(),
            onRetry = { if (hasMore && status.phase == TabLoadPhase.READY) onLoadMore() else onRetry() },
        )
        items.isEmpty() -> if (status.isPopularPreview) {
            EmptyBox(stringResource(Res.string.search_no_hot))
        } else {
            EmptySearchResults(hasMore, hasActiveFilters, onLoadMore, onClearFilters)
        }
        else -> content(items, hasMore, isLoadingMore, error)
    }
}

@Composable
fun <T> SearchPagedColumn(
    paged: PagedUiState<T>,
    status: TabSearchStatus,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    skeleton: @Composable () -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
    key: (Int, T) -> Any,
    hasActiveFilters: Boolean = false,
    onClearFilters: (() -> Unit)? = null,
    itemFilter: ((T) -> Boolean)? = null,
    itemContent: @Composable (T) -> Unit,
) {
    SearchPagedSection(paged, status, onRetry, onLoadMore, skeleton, hasActiveFilters, onClearFilters) { items, hasMore, isLoadingMore, error ->
        val visible = remember(items, itemFilter) {
            if (itemFilter == null) items else items.filter(itemFilter)
        }
        val listState = rememberLazyListState()
        LazyListPrefetchEffect(listState, visible.size, hasMore, isLoadingMore, error, onLoadMore)
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = topPadding,
                end = Spacing.lg,
                bottom = bottomPadding + navBarBottom + LocalNavBarBottomPadding.current,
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
            itemsIndexed(visible, key = key) { _, item -> itemContent(item) }
            loadMoreFooter(hasMore, isLoadingMore, onLoadMore, error)
        }
    }
}

@Composable
private fun EmptySearchResults(
    hasMore: Boolean,
    hasActiveFilters: Boolean,
    onContinue: () -> Unit,
    onClearFilters: (() -> Unit)?,
) {
    if (!hasMore) {
        EmptyBox(
            text = stringResource(Res.string.search_empty_result),
            hint = if (hasActiveFilters) stringResource(Res.string.search_empty_filter_hint) else null,
            actionLabel = if (hasActiveFilters && onClearFilters != null) {
                stringResource(Res.string.search_clear_filters)
            } else {
                null
            },
            onAction = if (hasActiveFilters) onClearFilters else null,
        )
    } else {
        EmptyBox(
            text = stringResource(Res.string.search_page_filtered_empty),
            actionLabel = stringResource(Res.string.search_continue),
            onAction = onContinue,
        )
    }
}
