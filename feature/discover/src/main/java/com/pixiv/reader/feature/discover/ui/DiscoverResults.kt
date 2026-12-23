package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType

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
        paged = viewModel.illustPaged.collectAsPagedUiState(),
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
        paged = viewModel.novelPaged.collectAsPagedUiState(),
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
        paged = viewModel.userPaged.collectAsPagedUiState(),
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
