package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.CardAuthor
import com.pixiv.reader.core.ui.component.card.SeriesBookCover
import com.pixiv.reader.core.ui.component.card.StatusPill
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun NovelSeriesHeaderLayout(
    title: String?,
    parts: Int,
    concluded: Boolean,
    totalWords: String?,
    author: CardAuthor?,
    onOpenAuthor: () -> Unit,
    caption: @Composable () -> Unit,
    coverUrl: String?,
    onOpenCover: () -> Unit,
    isAuthorFollowed: Boolean = false,
    isAuthorFollowing: Boolean = false,
    onToggleFollowAuthor: () -> Unit = {},
    isWatchlisted: Boolean = false,
    isWatchlisting: Boolean = false,
    onToggleWatchlist: () -> Unit = {},
    downloading: Boolean = false,
    onDownload: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            // 有真实封面图走 PixivImage，无则 MD3 图标容器兜底
            if (!coverUrl.isNullOrBlank()) {
                PixivImage(
                    url = coverUrl,
                    contentDescription = title,
                    modifier = Modifier
                        .width(110.dp)
                        .aspectRatio(3f / 4f)
                        .clip(AppShapes.card)
                        .clickable(onClick = onOpenCover),
                )
            } else {
                SeriesBookCover(
                    modifier = Modifier.size(width = 110.dp, height = 148.dp),
                    iconSize = 44.dp,
                )
            }
            Column(modifier = Modifier.padding(start = Spacing.lg).weight(1f)) {
                Text(
                    text = title.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.padding(top = Spacing.smPlus),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(
                        text = stringResource(Res.string.novel_series_parts, parts),
                        container = scheme.secondaryContainer,
                        content = scheme.onSecondaryContainer,
                        horizontalPadding = Spacing.md,
                        verticalPadding = 5.dp,
                    )
                    StatusPill(
                        text = stringResource(
                            if (concluded) Res.string.novel_series_concluded else Res.string.novel_series_ongoing,
                        ),
                        container = if (concluded) scheme.errorContainer else scheme.secondaryContainer,
                        content = if (concluded) scheme.onErrorContainer else scheme.onSecondaryContainer,
                        horizontalPadding = Spacing.md,
                        verticalPadding = 5.dp,
                    )
                }
                if (totalWords != null) {
                    Text(
                        text = stringResource(
                            Res.string.novel_series_total_chars,
                            totalWords,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Spacing.smPlus),
                    )
                }
            }
        }
        caption()
        if (author != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.mdPlus),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatar(
                    name = author.name,
                    avatarUrl = author.avatarUrl,
                    modifier = Modifier.size(Sizes.s44),
                )
                Text(
                    text = author.name.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenAuthor() }
                        .padding(start = Spacing.md),
                )
                FollowPillButton(
                    isFollowed = isAuthorFollowed,
                    enabled = !isAuthorFollowing,
                    onClick = onToggleFollowAuthor,
                    compact = true,
                )
            }
        }
        // 操作行：追更 + 下载（整系列 / 选取部分由弹窗决定）
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            FilledTonalButton(
                onClick = onToggleWatchlist,
                enabled = !isWatchlisting,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = if (isWatchlisted) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.s18),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (isWatchlisted) Res.string.novel_watchlisted else Res.string.novel_watch))
            }
            Button(
                onClick = onDownload,
                enabled = !downloading,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.s18),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.novel_download))
            }
        }
    }
}
