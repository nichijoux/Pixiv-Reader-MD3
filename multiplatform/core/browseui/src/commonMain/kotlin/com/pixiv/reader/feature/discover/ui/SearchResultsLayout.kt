package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.ui.component.list.SelectableResults
import com.pixiv.reader.core.ui.component.list.ResultCard
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.input.PageSelection
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchSession
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.feature.discover.state.TabLoadPhase
import com.pixiv.reader.feature.discover.state.TabSearchStatus
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
private fun <T> SearchPagedSection(
    paged: PagedUiState<T>,
    status: TabSearchStatus,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    skeleton: @Composable () -> Unit,
    hasActiveFilters: Boolean = false,
    onClearFilters: (() -> Unit)? = null,
    content: @Composable () -> Unit,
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
        else -> content()
    }
}

@Composable
internal fun <T> SearchResultList(
    session: SearchSession<T>,
    type: SearchType,
    paged: PagedUiState<T>,
    idOf: (T) -> Long,
    selection: PageSelection<Long>?,
    itemFilter: ((T) -> Boolean)? = null,
    grid: LazyStaggeredGridState? = null,
    list: LazyListState? = null,
    pinch: Boolean = false,
    itemContent: ResultCard<T>,
) {
    val status by session.status(type).collectAsState()
    val onLoadMore = { session.more(type) }
    val books = type == SearchType.NOVEL
    val filters = status.plan?.savedSnapshot?.filters
    SearchPagedSection(
        paged, status, onRetry = { session.prefetch(type, force = true) }, onLoadMore = onLoadMore,
        hasActiveFilters = filters != null && filters != SearchFilters(),
        onClearFilters = { session.applyFilters(SearchFilters(), force = true) },
        skeleton = {
            when (type) {
                SearchType.ILLUST -> IllustWaterfallSkeleton()
                SearchType.NOVEL -> NovelSearchSkeleton()
                SearchType.USER -> UserSearchSkeleton()
            }
        },
    ) {
        SelectableResults(paged, type == SearchType.ILLUST, books, false, idOf, selection, itemFilter, grid, list, pinch, onLoadMore, itemContent)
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
