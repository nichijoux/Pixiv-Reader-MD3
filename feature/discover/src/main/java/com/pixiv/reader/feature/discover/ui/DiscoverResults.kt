package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
    val status by viewModel.session.status(SearchType.ILLUST).collectAsStateWithLifecycle()
    val hasActiveFilters = (status.plan?.savedSnapshot?.filters ?: SearchFilters()) != SearchFilters()
    SearchPagedSection(
        paged = viewModel.illustPaged.collectAsPagedUiState(),
        status = status,
        onRetry = { viewModel.session.prefetch(SearchType.ILLUST, force = true) },
        onLoadMore = { viewModel.session.more(SearchType.ILLUST) },
        skeleton = { IllustWaterfallSkeleton() },
        hasActiveFilters = hasActiveFilters,
        onClearFilters = { viewModel.session.applyFilters(SearchFilters(), force = true) },
    ) { items, hasMore, isLoadingMore, error ->
        IllustWaterfallGrid(
            illusts = items,
            onItemClick = onOpenIllust,
            onLoadMore = { viewModel.session.more(SearchType.ILLUST) },
            hasMore = hasMore,
            isLoadingMore = isLoadingMore,
            error = error,
            onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
            onTagClick = { tag -> viewModel.session.submit(tag) },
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
    val status by viewModel.session.status(SearchType.NOVEL).collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val hasActiveFilters = (status.plan?.savedSnapshot?.filters ?: SearchFilters()) != SearchFilters()
    SearchPagedColumn(
        paged = viewModel.novelPaged.collectAsPagedUiState(),
        status = status,
        onRetry = { viewModel.session.prefetch(SearchType.NOVEL, force = true) },
        onLoadMore = { viewModel.session.more(SearchType.NOVEL) },
        skeleton = { NovelSearchSkeleton() },
        topPadding = Spacing.xs,
        bottomPadding = Spacing.xl,
        // 相邻分页可能返回同一小说，附带索引避免 key 冲突
        key = { index, novel -> "novel_${novel.id}_$index" },
        hasActiveFilters = hasActiveFilters,
        onClearFilters = { viewModel.session.applyFilters(SearchFilters(), force = true) },
        itemFilter = if (contentFilter.isActive) { novel -> contentFilter.accepts(novel) } else null,
    ) { novel ->
        NovelCard(
            novel = novel.toCardData(),
            onClick = { onOpenNovel(novel.id) },
            onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
            onToggleFavorite = { viewModel.toggleNovelFavorite(novel.id, it) },
            onTagClick = { tag -> viewModel.session.submit(tag) },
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
    val status by viewModel.session.status(SearchType.USER).collectAsStateWithLifecycle()
    SearchPagedColumn(
        paged = viewModel.userPaged.collectAsPagedUiState(),
        status = status,
        onRetry = { viewModel.session.prefetch(SearchType.USER, force = true) },
        onLoadMore = { viewModel.session.more(SearchType.USER) },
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
