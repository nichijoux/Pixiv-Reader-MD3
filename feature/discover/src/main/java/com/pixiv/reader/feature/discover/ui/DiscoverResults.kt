package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.toCardData
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.TabLoadPhase
import com.pixiv.reader.feature.discover.state.TabSearchStatus

@Composable
private fun <T> SearchPagedSection(
    paged: PagedState<T>,
    status: TabSearchStatus,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    skeleton: @Composable () -> Unit,
    hasActiveFilters: Boolean = false,
    onClearFilters: (() -> Unit)? = null,
    content: @Composable (items: List<T>, hasMore: Boolean, isLoadingMore: Boolean, error: String?) -> Unit,
) {
    val items by paged.items.collectAsStateWithLifecycle()
    val isLoading by paged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by paged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by paged.hasMore.collectAsStateWithLifecycle()
    val error by paged.error.collectAsStateWithLifecycle()

    // 未初始化或首载中一律展示骨架，彻底隔离空态误闪
    val waitingInitial = status.phase == TabLoadPhase.IDLE || status.phase == TabLoadPhase.LOADING
    when {
        (waitingInitial || isLoading || isLoadingMore) && items.isEmpty() -> skeleton()
        (status.phase == TabLoadPhase.ERROR || error != null) && items.isEmpty() -> ErrorBox(
            message = error.orEmpty(),
            onRetry = { if (hasMore && status.phase == TabLoadPhase.READY) onLoadMore() else onRetry() },
        )
        items.isEmpty() -> if (status.isPopularPreview) {
            EmptyBox(stringResource(R.string.search_no_hot))
        } else {
            EmptySearchResults(hasMore, hasActiveFilters, onLoadMore, onClearFilters)
        }
        else -> content(items, hasMore, isLoadingMore, error)
    }
}

@Composable
private fun <T> SearchPagedColumn(
    paged: PagedState<T>,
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
                        text = stringResource(com.pixiv.reader.core.ui.R.string.content_filtered_empty),
                        hint = stringResource(com.pixiv.reader.core.ui.R.string.content_filtered_count_hint, items.size),
                    )
                }
            }
            itemsIndexed(visible, key = key) { _, item -> itemContent(item) }
            loadMoreFooter(hasMore, isLoadingMore, onLoadMore, error)
        }
    }
}

@Composable
internal fun IllustSearchResults(
    viewModel: DiscoverViewModel,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
) {
    val status by viewModel.illustStatus.collectAsStateWithLifecycle()
    val hasActiveFilters = (status.plan?.savedSnapshot?.filters ?: SearchFilters()) != SearchFilters()
    SearchPagedSection(
        paged = viewModel.illustPaged,
        status = status,
        onRetry = { viewModel.retry(SearchType.ILLUST) },
        onLoadMore = { viewModel.loadMore(SearchType.ILLUST) },
        skeleton = { IllustWaterfallSkeleton() },
        hasActiveFilters = hasActiveFilters,
        onClearFilters = viewModel::clearFiltersAndRetry,
    ) { items, hasMore, isLoadingMore, error ->
        val uniqueItems = remember(items) { items.distinctBy { it.id } }
        IllustWaterfallGrid(
            illusts = uniqueItems,
            onItemClick = onOpenIllust,
            onLoadMore = { viewModel.loadMore(SearchType.ILLUST) },
            hasMore = hasMore,
            isLoadingMore = isLoadingMore,
            error = error,
            onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
            onTagClick = { tag -> viewModel.submitSearch(tag) },
            onOpenUser = onOpenUser,
            selectionMode = selectionMode,
            selectedIds = selectedIds,
            onToggleSelect = onToggleSelect,
        )
    }
}

@Composable
internal fun NovelSearchResults(
    viewModel: DiscoverViewModel,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
) {
    val status by viewModel.novelStatus.collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val hasActiveFilters = (status.plan?.savedSnapshot?.filters ?: SearchFilters()) != SearchFilters()
    SearchPagedColumn(
        paged = viewModel.novelPaged,
        status = status,
        onRetry = { viewModel.retry(SearchType.NOVEL) },
        onLoadMore = { viewModel.loadMore(SearchType.NOVEL) },
        skeleton = { NovelSearchSkeleton() },
        topPadding = Spacing.xs,
        bottomPadding = Spacing.xl,
        // 相邻分页可能返回同一小说，附带索引避免 key 冲突
        key = { index, novel -> "novel_${novel.id}_$index" },
        hasActiveFilters = hasActiveFilters,
        onClearFilters = viewModel::clearFiltersAndRetry,
        itemFilter = if (contentFilter.isActive) { novel -> contentFilter.accepts(novel) } else null,
    ) { novel ->
        NovelCard(
            novel = novel.toCardData(),
            onClick = { onOpenNovel(novel.id) },
            onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
            onToggleFavorite = { viewModel.toggleNovelFavorite(novel.id, it) },
            onTagClick = { tag -> viewModel.submitSearch(tag) },
            onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
            selectionMode = selectionMode,
            selected = novel.id in selectedIds,
            onToggleSelect = onToggleSelect?.let { toggle -> { toggle(novel.id) } },
        )
    }
}

@Composable
internal fun UserSearchResults(
    viewModel: DiscoverViewModel,
    onOpenUser: (Long) -> Unit,
) {
    val status by viewModel.userStatus.collectAsStateWithLifecycle()
    SearchPagedColumn(
        paged = viewModel.userPaged,
        status = status,
        onRetry = { viewModel.retry(SearchType.USER) },
        onLoadMore = { viewModel.loadMore(SearchType.USER) },
        skeleton = { UserSearchSkeleton() },
        topPadding = Spacing.lg,
        bottomPadding = Spacing.lg,
        // 重复用户及缺失 user 字段的条目需要按索引生成唯一键
        key = { index, preview -> "user_${preview.user?.id}_$index" },
    ) { preview ->
        CreatorProfileCard(
            profile = preview.toCreatorProfile(),
            onToggleFollow = { followed -> preview.user?.id?.let { viewModel.toggleFollowUser(it, followed) } },
            onClick = { preview.user?.id?.let(onOpenUser) },
        )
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
            text = stringResource(R.string.search_empty_result),
            hint = if (hasActiveFilters) stringResource(R.string.search_empty_filter_hint) else null,
            actionLabel = if (hasActiveFilters && onClearFilters != null) {
                stringResource(R.string.search_clear_filters)
            } else {
                null
            },
            onAction = if (hasActiveFilters) onClearFilters else null,
        )
    } else {
        EmptyBox(
            text = stringResource(R.string.search_page_filtered_empty),
            actionLabel = stringResource(R.string.search_continue),
            onAction = onContinue,
        )
    }
}
