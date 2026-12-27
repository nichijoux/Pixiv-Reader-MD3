package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.StatMetricItem
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.detail.DetailTags
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun NovelHeaderLayout(
    id: Long,
    title: String,
    publishDate: String?,
    authorId: Long?,
    authorName: String?,
    avatar: String?,
    words: String,
    favorites: String,
    views: String,
    allTags: List<String>,
    onOpenUser: (Long) -> Unit,
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    onSearchTag: (String) -> Unit,
    caption: @Composable () -> Unit,
) {
    Column(modifier = Modifier.padding(Spacing.lg)) {
        Text(
            text = title,
            style = novelTitleStyle(),
        )
        NovelAuthorRow(
            name = authorName,
            avatar = avatar,
            onOpenAuthor = authorId?.let { id -> { onOpenUser(id) } },
            isFollowed = isAuthorFollowed,
            isFollowing = isAuthorFollowing,
            onToggleFollow = onToggleFollowAuthor,
            compact = true,
            modifier = Modifier
                .padding(top = Spacing.md)
                .appTourTarget(
                    target = AppTourTarget.NOVEL_DETAIL_AUTHOR,
                    shape = RevealShape.RoundRect(16.dp),
                    padding = PaddingValues(6.dp),
                ),
        )
        if (!publishDate.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.DateRange,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(Res.string.novel_publish_date, publishDate),
                    style = novelMetaStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.xs),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StatMetricItem(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                value = words,
                label = stringResource(Res.string.novel_stat_word),
                modifier = Modifier.weight(1f),
                accent = SettingAccentTeal,
            )
            StatMetricItem(
                icon = Icons.Filled.Favorite,
                value = favorites,
                label = stringResource(Res.string.novel_stat_bookmark),
                modifier = Modifier.weight(1f),
                accent = SettingAccentPink,
            )
            StatMetricItem(
                icon = Icons.Filled.Visibility,
                value = views,
                label = stringResource(Res.string.novel_stat_view),
                modifier = Modifier.weight(1f),
                accent = SettingAccentBlue,
            )
        }
        DetailTags(id, allTags, stringResource(Res.string.novel_intro_collapse), onSearchTag, Modifier.padding(top = Spacing.md))
        caption()
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun NovelAuthorRow(
    name: String?,
    avatar: String?,
    onOpenAuthor: (() -> Unit)?,
    isFollowed: Boolean,
    isFollowing: Boolean,
    onToggleFollow: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .padding(end = Spacing.sm)
                .clip(AppShapes.pill)
                .clickable(enabled = onOpenAuthor != null) { onOpenAuthor?.invoke() }
                .padding(end = if (compact) Spacing.sm else Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) Spacing.smPlus else Spacing.md),
        ) {
            UserAvatar(
                name = name,
                avatarUrl = avatar,
                modifier = Modifier.size(if (compact) Sizes.s36 else Sizes.s44),
            )
            Text(
                text = name.orEmpty(),
                style = if (compact) novelAuthorStyle() else MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (compact && onOpenAuthor != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.s16),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FollowPillButton(
            isFollowed = isFollowed,
            enabled = !isFollowing,
            onClick = onToggleFollow,
            compact = true,
        )
    }
}
