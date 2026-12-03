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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.Novel
import com.pixiv.api.model.UserPreview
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
internal fun IllustSearchResults(
    viewModel: DiscoverViewModel,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
) {
    val items by viewModel.illustPaged.items.collectAsStateWithLifecycle()
    val isLoading by viewModel.illustPaged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.illustPaged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by viewModel.illustPaged.hasMore.collectAsStateWithLifecycle()
    val error by viewModel.illustPaged.error.collectAsStateWithLifecycle()
    val uniqueItems = remember(items) { items.distinctBy { it.id } }

    when {
        (isLoading || isLoadingMore) && items.isEmpty() -> IllustWaterfallSkeleton()
        error != null && items.isEmpty() -> ErrorBox(
            message = error.orEmpty(),
            onRetry = { if (hasMore) viewModel.loadMore(SearchType.ILLUST) else viewModel.retry() },
        )
        uniqueItems.isEmpty() -> EmptySearchResults(hasMore) { viewModel.loadMore(SearchType.ILLUST) }
        else -> IllustWaterfallGrid(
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
    val items by viewModel.novelPaged.items.collectAsStateWithLifecycle()
    val isLoading by viewModel.novelPaged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.novelPaged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by viewModel.novelPaged.hasMore.collectAsStateWithLifecycle()
    val error by viewModel.novelPaged.error.collectAsStateWithLifecycle()

    when {
        (isLoading || isLoadingMore) && items.isEmpty() -> NovelSearchSkeleton()
        error != null && items.isEmpty() -> ErrorBox(
            message = error.orEmpty(),
            onRetry = { if (hasMore) viewModel.loadMore(SearchType.NOVEL) else viewModel.retry() },
        )
        items.isEmpty() -> EmptySearchResults(hasMore) { viewModel.loadMore(SearchType.NOVEL) }
        else -> {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyListPrefetchEffect(
                state = listState,
                itemCount = items.size,
                hasMore = hasMore,
                isLoadingMore = isLoadingMore,
                error = error,
                onLoadMore = { viewModel.loadMore(SearchType.NOVEL) },
            )
            val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.xl + navBarBottom),
                verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                // 相邻分页可能返回同一小说，附带索引避免 key 冲突
                itemsIndexed(items, key = { index, novel -> "novel_${novel.id}_$index" }) { _, novel ->
                    NovelRow(
                        novel = novel,
                        onClick = { onOpenNovel(novel.id) },
                        onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                        onToggleFavorite = { nowFavorite ->
                            viewModel.toggleNovelFavorite(
                                novel.id,
                                nowFavorite
                            )
                        },
                        onTagClick = { tag ->
                            viewModel.onQueryChange(tag)
                            viewModel.search()
                        },
                        onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
                    )
                }
                loadMoreFooter(
                    hasMore = hasMore,
                    isLoadingMore = isLoadingMore,
                    onLoadMore = { viewModel.loadMore(SearchType.NOVEL) },
                    error = error,
                )
            }
        }
    }
}

@Composable
private fun NovelRow(
    novel: Novel,
    onClick: () -> Unit,
    onOpenAuthor: () -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onTagClick: (String) -> Unit,
    onSeriesClick: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    NovelCard(
        novel = novel.toCardData(),
        onClick = onClick,
        onOpenAuthor = onOpenAuthor,
        onToggleFavorite = onToggleFavorite,
        onTagClick = onTagClick,
        onSeriesClick = onSeriesClick,
        modifier = modifier,
    )
}

@Composable
internal fun UserSearchResults(
    viewModel: DiscoverViewModel,
    onOpenUser: (Long) -> Unit,
) {
    val items by viewModel.userPaged.items.collectAsStateWithLifecycle()
    val isLoading by viewModel.userPaged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.userPaged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by viewModel.userPaged.hasMore.collectAsStateWithLifecycle()
    val error by viewModel.userPaged.error.collectAsStateWithLifecycle()

    when {
        (isLoading || isLoadingMore) && items.isEmpty() -> UserSearchSkeleton()
        error != null && items.isEmpty() -> ErrorBox(
            message = error.orEmpty(),
            onRetry = { if (hasMore) viewModel.loadMore(SearchType.USER) else viewModel.retry() },
        )
        items.isEmpty() -> EmptySearchResults(hasMore) { viewModel.loadMore(SearchType.USER) }
        else -> {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyListPrefetchEffect(
                state = listState,
                itemCount = items.size,
                hasMore = hasMore,
                isLoadingMore = isLoadingMore,
                error = error,
                onLoadMore = { viewModel.loadMore(SearchType.USER) },
            )
            val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = Spacing.lg,
                    end = Spacing.lg,
                    bottom = Spacing.lg + navBarBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                // 重复用户及缺失 user 字段的条目需要按索引生成唯一键
                itemsIndexed(items, key = { index, preview -> "user_${preview.user?.id}_$index" }) { _, preview ->
                    UserRow(
                        preview = preview,
                        onClick = { preview.user?.id?.let(onOpenUser) },
                        onToggleFollow = { followed ->
                            preview.user?.id?.let { viewModel.toggleFollowUser(it, followed) }
                        },
                    )
                }
                loadMoreFooter(
                    hasMore = hasMore,
                    isLoadingMore = isLoadingMore,
                    onLoadMore = { viewModel.loadMore(SearchType.USER) },
                    error = error,
                )
            }
        }
    }
}

@Composable
private fun EmptySearchResults(hasMore: Boolean, onContinue: () -> Unit) {
    if (!hasMore) {
        EmptyBox(stringResource(R.string.search_empty_result))
    } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onContinue) {
                Text(stringResource(R.string.search_continue))
            }
        }
    }
}

@Composable
private fun UserRow(
    preview: UserPreview,
    onClick: () -> Unit,
    onToggleFollow: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    CreatorProfileCard(
        profile = preview.toCreatorProfile(),
        onToggleFollow = onToggleFollow,
        onClick = onClick,
        modifier = modifier,
    )
}
