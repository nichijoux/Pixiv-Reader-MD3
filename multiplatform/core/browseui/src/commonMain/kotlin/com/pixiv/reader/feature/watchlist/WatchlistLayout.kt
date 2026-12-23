package com.pixiv.reader.feature.watchlist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.SeriesBookCover
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.card.SeriesCardLayout
import com.pixiv.reader.core.ui.component.card.pixivCardResources
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun <T> WatchlistLayout(
    manga: Boolean,
    mangaOnly: Boolean,
    onSelect: (Boolean) -> Unit,
    state: PagedUiState<T>,
    key: (T) -> Long,
    data: @Composable (T) -> SeriesCardData,
    formatCharacters: (Int) -> String,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpen: (T) -> Unit,
    onRemove: (T) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (!mangaOnly) {
            PillSegmentedRow(
                options = listOf(false to Res.string.watchlist_type_novel, true to Res.string.watchlist_type_manga),
                selected = manga,
                onSelect = onSelect,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            )
        }
        PagedFeedLayout(state, stringResource(Res.string.watchlist_empty), onRetry) {
            if (manga) MangaWatchlistGrid(it, key, data, onLoadMore, onOpen, onRemove)
            else NovelWatchlistList(it, key, data, formatCharacters, onLoadMore, onOpen)
        }
    }
}

@Composable
private fun <T> NovelWatchlistList(
    state: PagedUiState<T>,
    key: (T) -> Long,
    data: @Composable (T) -> SeriesCardData,
    formatCharacters: (Int) -> String,
    onLoadMore: () -> Unit,
    onOpen: (T) -> Unit,
) {
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.sm,
            bottom = Spacing.lg + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(state.items, key = { "novel_${key(it)}" }) { series ->
            SeriesCardLayout(
                resources = pixivCardResources,
                data = data(series),
                formatCharacters = formatCharacters,
                onClick = { onOpen(series) },
                modifier = animateFeedItem(Modifier, motionScheme),
            )
        }
        loadMoreFooter(
            hasMore = state.hasMore,
            isLoadingMore = state.isLoadingMore,
            onLoadMore = onLoadMore,
            error = state.error,
        )
    }
}

/**
 * 漫画追更瀑布流：3:4 封面 + 话数徽章 + 取消追更钮 + 标题/作者。
 */
@Composable
private fun <T> MangaWatchlistGrid(
    state: PagedUiState<T>,
    key: (T) -> Long,
    data: @Composable (T) -> SeriesCardData,
    onLoadMore: () -> Unit,
    onOpen: (T) -> Unit,
    onRemove: (T) -> Unit,
) {
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.md,
            top = Spacing.md,
            end = Spacing.md,
            bottom = Spacing.md + navBarBottom,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalItemSpacing = Spacing.sm,
    ) {
        items(state.items, key = { key(it) }) { series ->
            MangaWatchlistCard(
                series = data(series),
                onClick = { onOpen(series) },
                onRemove = { onRemove(series) },
                modifier = animateFeedItem(Modifier, motionScheme),
            )
        }
        loadMoreFooter(
            hasMore = state.hasMore,
            isLoadingMore = state.isLoadingMore,
            onLoadMore = onLoadMore,
            span = StaggeredGridItemSpan.FullLine,
            error = state.error,
        )
    }
}

@Composable
private fun MangaWatchlistCard(
    series: SeriesCardData,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(AppShapes.cardLarge)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(AppShapes.card),
        ) {
            val coverUrl = series.coverUrl
            if (!coverUrl.isNullOrBlank()) {
                PixivImage(
                    url = coverUrl,
                    contentDescription = series.title,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                SeriesBookCover(modifier = Modifier.fillMaxSize(), iconSize = 48.dp)
            }
            // 左上话数徽章（ImageScrim 70% 黑底白字，与排行卡徽标同语汇）
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(Spacing.sm),
                color = ImageScrim,
                shape = AppShapes.small,
            ) {
                Text(
                    text = stringResource(Res.string.watchlist_manga_chapters, series.partsCount),
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
            // 右上取消追更（外层 48dp 热区满足 M3 最小触控目标，内层 32dp ImageScrim 视觉圆底）
            val removeInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(Sizes.s48)
                    .clickable(
                        role = Role.Button,
                        interactionSource = removeInteraction,
                        indication = null,
                        onClick = onRemove,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(Sizes.s32)
                        .clip(CircleShape)
                        .background(ImageScrim)
                        .indication(removeInteraction, ripple(bounded = true, color = Color.White)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsOff,
                        contentDescription = stringResource(Res.string.watchlist_unwatch),
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(Spacing.smPlus)) {
            Text(
                text = series.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!series.authorName.isNullOrBlank()) {
                Text(
                    text = series.authorName.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
    }
}
