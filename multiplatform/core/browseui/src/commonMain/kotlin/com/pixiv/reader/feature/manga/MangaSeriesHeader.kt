package com.pixiv.reader.feature.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.SeriesBookCover
import com.pixiv.reader.core.ui.component.card.StatusPill
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.floatingDetailActionsEnabled
import com.pixiv.reader.core.ui.component.text.HtmlCaptionText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun MangaSeriesLayout(
    coverUrl: String?,
    title: String,
    caption: String?,
    authorId: Long?,
    authorName: String,
    authorAvatarUrl: String?,
    chapters: Int,
    isWatchlisted: Boolean,
    isWatchlisting: Boolean,
    onToggleWatchlist: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (header: @Composable () -> Unit) -> Unit,
) {
    val watch = DetailBottomAction(
        icon = if (isWatchlisted) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
        label = stringResource(if (isWatchlisted) Res.string.manga_series_watchlisted else Res.string.manga_series_watchlist),
        active = isWatchlisted,
        enabled = !isWatchlisting,
        accent = SettingAccentAmber,
        onClick = onToggleWatchlist,
    )
    val actions = buildList {
        add(watch)
        if (authorId != null && authorId > 0L) {
            add(
                DetailBottomAction(
                    icon = Icons.Filled.Person,
                    label = stringResource(Res.string.reverse_search_open_author),
                    accent = SettingAccentBlue,
                    onClick = { onOpenUser(authorId) },
                ),
            )
        }
    }
    DetailActionOverlay(actions, modifier) { bottom ->
        CompositionLocalProvider(LocalNavBarBottomPadding provides LocalNavBarBottomPadding.current + bottom) {
            content {
                MangaSeriesHeader(
                    coverUrl, title, caption, authorId, authorName, authorAvatarUrl, chapters,
                    watch, onOpenIllust, onOpenUser,
                )
            }
        }
    }
}

@Composable
private fun MangaSeriesHeader(
    coverUrl: String?,
    title: String,
    caption: String?,
    authorId: Long?,
    authorName: String,
    authorAvatarUrl: String?,
    chapters: Int,
    watch: DetailBottomAction,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 128.dp)
                    .clip(AppShapes.card),
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    PixivImage(
                        url = coverUrl,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SeriesBookCover(modifier = Modifier.fillMaxSize(), iconSize = 48.dp)
                }
            }
            Column(
                modifier = Modifier
                    .padding(start = Spacing.md)
                    .weight(1f),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .padding(top = Spacing.sm)
                        .clip(AppShapes.small)
                        .clickable { authorId?.let(onOpenUser) }
                        .padding(end = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                ) {
                    UserAvatar(
                        name = authorName,
                        avatarUrl = authorAvatarUrl,
                        modifier = Modifier.size(Sizes.s20),
                    )
                    Text(
                        text = authorName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusPill(
                    text = stringResource(Res.string.manga_series_chapters, chapters),
                    container = MaterialTheme.colorScheme.secondaryContainer,
                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                    horizontalPadding = Spacing.md,
                    verticalPadding = 5.dp,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
                if (!floatingDetailActionsEnabled) {
                    FilledTonalButton(
                        onClick = watch.onClick,
                        enabled = watch.enabled,
                        modifier = Modifier.padding(top = Spacing.sm),
                    ) {
                        Text(watch.label)
                    }
                }
            }
        }
        if (!caption.isNullOrBlank()) {
            HtmlCaptionText(
                html = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.md),
                onOpenIllust = onOpenIllust,
                onOpenUser = onOpenUser,
            )
        }
    }
}

/**
 * 系列头骨架：与 [MangaSeriesHeader] 同规格（96×128 封面块 + 右侧信息列 + 简介行），
 * 供 [IllustWaterfallSkeleton] 整行 header 槽位使用，避免加载态结构错位。
 */
@Composable
fun MangaSeriesHeaderSkeleton() {
    val color = skeletonPulseColor(label = "mangaSeriesHeaderSkeleton")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            SkeletonBlock(
                modifier = Modifier
                    .size(width = 96.dp, height = 128.dp)
                    .clip(AppShapes.card),
                color = color,
            )
            Column(
                modifier = Modifier
                    .padding(start = Spacing.md)
                    .weight(1f),
            ) {
                SkeletonBlock(
                    modifier = Modifier.fillMaxWidth(0.85f).height(18.dp).clip(AppShapes.tiny),
                    color = color,
                )
                SkeletonBlock(
                    modifier = Modifier
                        .padding(top = Spacing.sm)
                        .fillMaxWidth(0.5f)
                        .height(18.dp)
                        .clip(AppShapes.tiny),
                    color = color,
                )
                Row(
                    modifier = Modifier.padding(top = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SkeletonBlock(
                        modifier = Modifier.size(Sizes.s20).clip(AppShapes.circle),
                        color = color,
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .padding(start = Spacing.xsPlus)
                            .width(88.dp)
                            .height(10.dp)
                            .clip(AppShapes.tiny),
                        color = color,
                    )
                }
                SkeletonBlock(
                    modifier = Modifier
                        .padding(top = Spacing.xs)
                        .width(64.dp)
                        .height(10.dp)
                        .clip(AppShapes.tiny),
                    color = color,
                )
                SkeletonBlock(
                    modifier = Modifier
                        .padding(top = Spacing.sm)
                        .width(104.dp)
                        .height(36.dp)
                        .clip(AppShapes.pill),
                    color = color,
                )
            }
        }
        SkeletonBlock(
            modifier = Modifier
                .padding(top = Spacing.md)
                .fillMaxWidth()
                .height(10.dp)
                .clip(AppShapes.tiny),
            color = color,
        )
    }
}

@Composable
fun MangaSeriesScaffold(
    onBack: () -> Unit,
    notifications: @Composable (Modifier) -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        snackbarHost = { notifications(Modifier.navigationBarsPadding()) },
        topBar = {
            BackTopAppBar(title = stringResource(Res.string.manga_series_title), onBack = onBack)
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding -> content(Modifier.padding(padding)) }
}
