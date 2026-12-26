package com.pixiv.reader.feature.follow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.grid.PagedWaterfallGrid
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.FilteredAutoLoadMoreEffect
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun <T> FollowFeedLayout(
    page: PagedUiState<T>,
    rawCount: Int,
    filterKey: Any?,
    isCompact: Boolean,
    scrollToTopKey: Int,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    key: (T) -> Any,
    grid: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    itemContent: @Composable (T) -> Unit,
) {
    FilteredAutoLoadMoreEffect(
        filterKey, rawCount, page.items.size, page.hasMore, page.isLoading || page.isLoadingMore, page.error, onLoadMore,
    )
    when (feedPhase(page.isLoading, page.items.isNotEmpty() || page.error == null && page.hasMore, page.error != null)) {
        FeedPhase.LOADING -> if (isCompact) FollowFeedListSkeleton() else IllustWaterfallSkeleton(
            minColumnWidth = 240.dp,
            contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, top = Spacing.md, bottom = Spacing.lg),
        )

        FeedPhase.ERROR -> ErrorBox(
            message = null,
            onRetry = onRetry,
            // 可滚动 → 空态也能触发下拉刷新（否则 PullToRefreshBox 收不到嵌套滚动）
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        )
        FeedPhase.EMPTY -> EmptyBox(
            text = if (rawCount > 0) {
                stringResource(Res.string.content_filtered_empty)
            } else {
                stringResource(Res.string.follow_empty)
            },
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        )
        FeedPhase.CONTENT -> {
            val padding = if (isCompact) Spacing.smPlus else Spacing.md
            PagedWaterfallGrid(
                page = page,
                state = grid,
                key = key,
                columns = if (isCompact) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(240.dp),
                contentPadding = PaddingValues(
                    start = padding,
                    end = padding,
                    top = padding,
                    bottom = Spacing.lg + LocalNavBarBottomPadding.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
                verticalSpacing = if (isCompact) Spacing.smPlus else Spacing.sm,
                prefetchDistance = if (isCompact) 5 else 8,
                scrollToTopKey = scrollToTopKey,
                filteredCount = rawCount,
                onLoadMore = onLoadMore,
                itemContent = { item, _ -> itemContent(item) },
            )
        }
    }
}

/** 手机单列流骨架：封面块 + 标题 2 行 + 作者行（对齐单列卡片布局）。 */
@Composable
private fun FollowFeedListSkeleton() {
    val color = skeletonPulseColor(label = "followFeedSkeleton")
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.smPlus,
            end = Spacing.smPlus,
            top = Spacing.smPlus,
            bottom = Spacing.lg + LocalNavBarBottomPadding.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(count = 3) {
            Column(
                modifier = Modifier
                    .clip(AppShapes.cardLarge)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(AppShapes.cardLargeTop),
                    color = color,
                )
                Column(modifier = Modifier.padding(Spacing.smPlus)) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(14.dp)
                            .clip(AppShapes.tiny),
                        color = color,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .padding(top = Spacing.sm)
                            .fillMaxWidth(0.55f)
                            .height(12.dp)
                            .clip(AppShapes.tiny),
                        color = color,
                    )
                    Row(
                        modifier = Modifier.padding(top = Spacing.smPlus),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .size(Sizes.s20)
                                .clip(CircleShape),
                            color = color,
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .padding(start = Spacing.xsPlus)
                                .width(80.dp)
                                .height(10.dp)
                                .clip(AppShapes.tiny),
                            color = color,
                        )
                    }
                }
            }
        }
    }
}
