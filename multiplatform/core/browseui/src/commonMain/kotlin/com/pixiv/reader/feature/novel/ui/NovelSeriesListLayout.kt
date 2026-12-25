package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.floatingDetailActionsEnabled
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun <T> NovelSeriesListLayout(
    items: List<T>,
    key: (T) -> Long,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    isWatchlisted: Boolean,
    isWatchlisting: Boolean,
    onToggleWatchlist: () -> Unit,
    downloading: Boolean,
    onDownload: () -> Unit,
    header: (@Composable () -> Unit)?,
    exportStatus: String? = null,
    content: @Composable (T, Modifier) -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme

    when {
        isLoading && items.isEmpty() && header == null -> NovelSeriesSkeleton()
        error != null && items.isEmpty() && header == null ->
            ErrorBox(message = error.orEmpty(), onRetry = onRetry)

        items.isEmpty() && header == null -> EmptyBox(stringResource(Res.string.novel_not_found))
        else -> {
            val watch = DetailBottomAction(
                icon = if (isWatchlisted) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
                label = stringResource(if (isWatchlisted) Res.string.novel_watchlisted else Res.string.novel_watch),
                active = isWatchlisted,
                enabled = !isWatchlisting,
                accent = SettingAccentAmber,
                onClick = onToggleWatchlist,
            )
            val download = DetailBottomAction(
                icon = Icons.Filled.Download,
                label = stringResource(Res.string.novel_download),
                enabled = !downloading,
                accent = SettingAccentBlue,
                onClick = onDownload,
            )
            val actions = if (header != null) listOf(watch, download) else emptyList()
            DetailActionOverlay(actions) { bottom ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                ) {
                    if (header != null) item(key = "header") {
                        Column {
                            header()
                            if (exportStatus != null) Text(
                                text = exportStatus,
                                style = novelMetaStyle(),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                            )
                            if (!floatingDetailActionsEnabled) NovelSeriesButtons(watch, download)
                        }
                    }
                    item(key = "volumes_section") {
                        Text(
                            text = stringResource(
                                Res.string.novel_series_volumes_section,
                                items.size
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xsPlus),
                        )
                    }
                    items(items, key = key) { novel ->
                        content(novel, animateFeedItem(Modifier.padding(horizontal = Spacing.lg), motionScheme))
                    }
                    loadMoreFooter(
                        hasMore = hasMore,
                        isLoadingMore = isLoadingMore,
                        onLoadMore = onLoadMore,
                        error = error,
                    )
                    item(key = "bottom_space") {
                        Spacer(Modifier.navigationBarsPadding().height(Spacing.xl + bottom))
                    }
                }
            }
        }
    }
}

/**
 * 系列页加载骨架：仿 [SeriesHeader] + 分册占位（复用 [NovelCardSkeleton]）。
 * 结构与真实页一致（LazyColumn + 同款间距），切到真实内容时不产生布局跳变。
 */
@Composable
internal fun NovelSeriesSkeleton(modifier: Modifier = Modifier) {
    val color = skeletonPulseColor(label = "novelSeriesSkeleton")
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        item(key = "skeleton_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    // 与 SeriesHeader 同规格（110 × 3:4）
                    SkeletonBlock(
                        modifier = Modifier
                            .width(110.dp)
                            .aspectRatio(3f / 4f)
                            .clip(AppShapes.card),
                        color = color,
                    )
                    Column(modifier = Modifier.padding(start = Spacing.lg).weight(1f)) {
                        SkeletonBlock(
                            modifier = Modifier.fillMaxWidth(0.9f).height(20.dp).clip(AppShapes.tiny),
                            color = color,
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .padding(top = Spacing.sm)
                                .fillMaxWidth(0.55f)
                                .height(20.dp)
                                .clip(AppShapes.tiny),
                            color = color,
                        )
                        Row(
                            modifier = Modifier.padding(top = Spacing.smPlus),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            repeat(2) {
                                SkeletonBlock(
                                    modifier = Modifier.width(64.dp).height(24.dp).clip(AppShapes.pill),
                                    color = color,
                                )
                            }
                        }
                        SkeletonBlock(
                            modifier = Modifier
                                .padding(top = Spacing.smPlus)
                                .width(96.dp)
                                .height(12.dp)
                                .clip(AppShapes.tiny),
                            color = color,
                        )
                    }
                }
                SkeletonBlock(
                    modifier = Modifier
                        .padding(top = Spacing.mdPlus)
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(AppShapes.tiny),
                    color = color,
                )
                SkeletonBlock(
                    modifier = Modifier
                        .padding(top = Spacing.sm)
                        .fillMaxWidth(0.7f)
                        .height(12.dp)
                        .clip(AppShapes.tiny),
                    color = color,
                )
                Row(
                    modifier = Modifier.padding(top = Spacing.mdPlus),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBlock(
                        modifier = Modifier.size(Sizes.s44).clip(AppShapes.circle),
                        color = color,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .padding(start = Spacing.md)
                            .width(120.dp)
                            .height(14.dp)
                            .clip(AppShapes.tiny),
                        color = color,
                    )
                    Box(Modifier.weight(1f))
                    SkeletonBlock(
                        modifier = Modifier.width(72.dp).height(28.dp).clip(AppShapes.pill),
                        color = color,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    repeat(2) {
                        SkeletonBlock(
                            modifier = Modifier.weight(1f).height(40.dp).clip(AppShapes.pill),
                            color = color,
                        )
                    }
                }
            }
        }
        // 分册卡占位（与真实列表同款卡骨架）
        items(count = 4) {
            NovelCardSkeleton(color = color, modifier = Modifier.padding(horizontal = Spacing.lg))
        }
    }
}
