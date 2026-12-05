package com.pixiv.reader.feature.discover.ui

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
import com.pixiv.reader.core.network.paging.PagedState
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
import com.pixiv.reader.feature.discover.state.SearchType

@Composable
private fun <T> SearchPagedSection(
    paged: PagedState<T>,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    skeleton: @Composable () -> Unit,
    content: @Composable (items: List<T>, hasMore: Boolean, isLoadingMore: Boolean, error: String?) -> Unit,
) {
    val items by paged.items.collectAsStateWithLifecycle()
    val isLoading by paged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by paged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by paged.hasMore.collectAsStateWithLifecycle()
    val error by paged.error.collectAsStateWithLifecycle()

    when {
        (isLoading || isLoadingMore) && items.isEmpty() -> skeleton()
        error != null && items.isEmpty() -> ErrorBox(
            message = error.orEmpty(),
            onRetry = { if (hasMore) onLoadMore() else onRetry() },
        )
        items.isEmpty() -> EmptySearchResults(hasMore, onLoadMore)
        else -> content(items, hasMore, isLoadingMore, error)
    }
}

@Composable
private fun <T> SearchPagedColumn(
    paged: PagedState<T>,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    skeleton: @Composable () -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
    key: (Int, T) -> Any,
    itemContent: @Composable (T) -> Unit,
) {
    SearchPagedSection(paged, onRetry, onLoadMore, skeleton) { items, hasMore, isLoadingMore, error ->
        val listState = rememberLazyListState()
        LazyListPrefetchEffect(listState, items.size, hasMore, isLoadingMore, error, onLoadMore)
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.lg, top = topPadding, end = Spacing.lg, bottom = bottomPadding + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            itemsIndexed(items, key = key) { _, item -> itemContent(item) }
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
    SearchPagedSection(
        paged = viewModel.illustPaged,
        onRetry = viewModel::retry,
        onLoadMore = { viewModel.loadMore(SearchType.ILLUST) },
        skeleton = { IllustWaterfallSkeleton() },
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
) {
    SearchPagedColumn(
        paged = viewModel.novelPaged,
        onRetry = viewModel::retry,
        onLoadMore = { viewModel.loadMore(SearchType.NOVEL) },
        skeleton = { NovelSearchSkeleton() },
        topPadding = Spacing.xs,
        bottomPadding = Spacing.xl,
        // 相邻分页可能返回同一小说，附带索引避免 key 冲突
        key = { index, novel -> "novel_${novel.id}_$index" },
    ) { novel ->
        NovelCard(
            novel = novel.toCardData(),
            onClick = { onOpenNovel(novel.id) },
            onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
            onToggleFavorite = { viewModel.toggleNovelFavorite(novel.id, it) },
            onTagClick = { tag ->
                viewModel.onQueryChange(tag)
                viewModel.search()
            },
            onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
        )
    }
}

@Composable
internal fun UserSearchResults(
    viewModel: DiscoverViewModel,
    onOpenUser: (Long) -> Unit,
) {
    SearchPagedColumn(
        paged = viewModel.userPaged,
        onRetry = viewModel::retry,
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
private fun EmptySearchResults(hasMore: Boolean, onContinue: () -> Unit) {
    if (!hasMore) {
        EmptyBox(stringResource(R.string.search_empty_result))
    } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onContinue) { Text(stringResource(R.string.search_continue)) }
        }
    }
}
