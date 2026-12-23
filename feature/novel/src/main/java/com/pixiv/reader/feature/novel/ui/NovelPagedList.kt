package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.list.PagedUiState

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
    NovelFeedLayout(
        page = PagedUiState(displayItems, isLoading, isLoadingMore, hasMore, error),
        rawCount = items.size,
        filterKey = effectiveFilterKey,
        emptyText = emptyText,
        filteredEmptyText = filteredEmptyText,
        contentFilterActive = contentFilter.isActive,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        onRetry = onRetry,
        onLoadMore = onLoadMore,
        header = header,
        scrollToTopKey = scrollToTopKey,
        key = { it.id },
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
