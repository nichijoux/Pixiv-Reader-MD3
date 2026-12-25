package com.pixiv.reader.core.ranking.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.grid.rememberWaterfallGridCells
import com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect
import com.pixiv.reader.core.ui.component.list.LazyStaggeredGridPrefetchEffect
import com.pixiv.reader.core.ui.component.list.LoadMoreItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun <T> RankingContent(
    mode: RankingModeInfo,
    isActivated: Boolean,
    items: List<T>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    onRetry: (String) -> Unit,
    onLoadMore: (String) -> Unit,
    emptyText: String,
    hasContentFilter: Boolean = false,
    filter: ((T) -> Boolean)? = null,
    filterKey: Any? = null,
    filteredEmptyText: String? = null,
    skeleton: @Composable () -> Unit = {},
    gridMinColumnWidth: Dp? = null,
    itemContent: @Composable (T, Int) -> Unit,
) {
    val canContinue = hasMore && !isLoading && isActivated
    val contentState = feedPhase(
        loading = isLoading || (hasMore && !isActivated),
        hasItems = items.isNotEmpty() || canContinue,
        hasError = error != null,
    )
    // transitionSpec 非组合上下文：规格须在组合期取好再闭包捕获
    val rankFade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    AnimatedContent(
        targetState = contentState,
        transitionSpec = {
            fadeIn(animationSpec = rankFade)
                .togetherWith(fadeOut(animationSpec = rankFade))
        },
        label = "rankPage",
    ) { state ->
        when (state) {
            FeedPhase.CONTENT -> RankingPage(
                modeValue = mode.value,
                items = items,
                isLoading = isLoading,
                canContinue = canContinue,
                isLoadingMore = isLoadingMore,
                hasMore = hasMore,
                error = error,
                onRetry = onRetry,
                onLoadMore = onLoadMore,
                emptyText = emptyText,
                hasContentFilter = hasContentFilter,
                filter = filter,
                filterKey = filterKey,
                filteredEmptyText = filteredEmptyText,
                gridMinColumnWidth = gridMinColumnWidth,
                itemContent = itemContent,
                modifier = Modifier.fillMaxSize(),
            )
            FeedPhase.ERROR -> ErrorBox(
                message = error,
                onRetry = { onRetry(mode.value) },
                modifier = Modifier.fillMaxSize(),
            )
            FeedPhase.EMPTY -> EmptyBox(emptyText, Modifier.fillMaxSize())
            FeedPhase.LOADING -> Box(Modifier.fillMaxSize()) { skeleton() }
        }
    }
}

/**
 * [items] 含被过滤隐藏项，名次取其在原列表中的位置；条目挂 `animateItem` 实现进榜淡入与重排平滑。
 */
@Composable
private fun <T> RankingPage(
    modeValue: String,
    items: List<T>,
    isLoading: Boolean,
    canContinue: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    onRetry: (String) -> Unit,
    onLoadMore: (String) -> Unit,
    emptyText: String,
    hasContentFilter: Boolean,
    filter: ((T) -> Boolean)?,
    filterKey: Any?,
    filteredEmptyText: String?,
    gridMinColumnWidth: Dp?,
    itemContent: @Composable (T, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 外层 AnimatedContent 退场淡出期间仍会随最新状态重组；保留内部三态保护，避免切换日期时短暂闪现空态。
    when (feedPhase(loading = isLoading, hasItems = items.isNotEmpty() || canContinue, hasError = error != null)) {
        FeedPhase.LOADING -> {
            LoadingBox(modifier)
            return
        }
        FeedPhase.ERROR -> {
            ErrorBox(message = error, onRetry = { onRetry(modeValue) }, modifier = modifier)
            return
        }
        FeedPhase.EMPTY -> {
            EmptyBox(emptyText, modifier)
            return
        }
        FeedPhase.CONTENT -> Unit
    }
    // 名次取该项在原始 items 中的位置 + 1（过滤只隐藏不匹配项，不重排）。
    // 结果随 (items, filterKey) 记忆：filter 谓词本身不稳定，避免每次重组全量重算
    val visibleIndices = remember(items, filterKey) {
        if (filter == null) null else {
            val indices = IntArray(items.size)
            var count = 0
            items.forEachIndexed { index, item ->
                if (filter(item)) {
                    indices[count++] = index
                }
            }
            if (count == items.size) null else indices.copyOf(count)
        }
    }
    val visibleCount = visibleIndices?.size ?: items.size
    fun originalIndex(position: Int) = visibleIndices?.get(position) ?: position
    if (visibleCount > 0) {
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val listPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.xl + navBarBottom)
        if (gridMinColumnWidth != null) {
            val gridState = androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState()
            LazyStaggeredGridPrefetchEffect(
                state = gridState,
                itemCount = visibleCount,
                hasMore = canContinue,
                isLoadingMore = isLoadingMore,
                error = error,
                onLoadMore = { onLoadMore(modeValue) },
            )
            LazyVerticalStaggeredGrid(
                state = gridState,
                columns = rememberWaterfallGridCells(gridMinColumnWidth),
                modifier = modifier.fillMaxSize(),
                contentPadding = listPadding,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalItemSpacing = Spacing.sm,
            ) {
                // key 用原始榜单索引：过滤只隐藏不改序、分页只追加，列表内稳定唯一
                items(count = visibleCount, key = { originalIndex(it) }) { position ->
                    val index = originalIndex(position)
                    Box(modifier = Modifier.fillMaxWidth()) { itemContent(items[index], index + 1) }
                }
                loadMoreFooter(
                    hasMore = canContinue,
                    isLoadingMore = isLoadingMore,
                    onLoadMore = { onLoadMore(modeValue) },
                    span = StaggeredGridItemSpan.FullLine,
                    error = error,
                )
            }
        } else {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyListPrefetchEffect(
                state = listState,
                itemCount = visibleCount,
                hasMore = canContinue,
                isLoadingMore = isLoadingMore,
                error = error,
                onLoadMore = { onLoadMore(modeValue) },
            )
            LazyColumn(state = listState, modifier = modifier.fillMaxSize(), contentPadding = listPadding) {
                items(count = visibleCount, key = { originalIndex(it) }) { position ->
                    val index = originalIndex(position)
                    Box(modifier = Modifier.fillMaxWidth()) { itemContent(items[index], index + 1) }
                }
                loadMoreFooter(canContinue, isLoadingMore, { onLoadMore(modeValue) }, error)
            }
        }
    } else if (canContinue) {
        // 受上限保护的自动续页入口：跳过连续被过滤的空页
        LazyColumn(modifier = modifier.fillMaxSize()) {
            item(key = "load_more") {
                LoadMoreItem(
                    isLoadingMore = isLoadingMore,
                    onLoadMore = { onLoadMore(modeValue) },
                    hasMore = hasMore,
                    error = error,
                    itemCount = items.size,
                    autoContinueWhenEmpty = true,
                    autoLoad = items.isNotEmpty(),
                )
            }
        }
    } else {
        val emptyMessage = filteredEmptyText
            ?: if (hasContentFilter && items.isNotEmpty()) {
                stringResource(Res.string.content_filtered_empty)
            } else {
                emptyText
            }
        EmptyBox(emptyMessage, modifier)
    }
}
