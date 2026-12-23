package com.pixiv.reader.core.ui.component.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.StatMetricItem
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.component.input.VerticalActionButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors

@Composable
fun IllustInfoLayout(
    illustId: Long,
    title: String,
    authorId: Long?,
    authorName: String?,
    avatarUrl: String?,
    views: String,
    bookmarks: String,
    pageCount: Int,
    allTags: List<String>,
    strings: IllustDetailStrings,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenViewer: (Int) -> Unit,
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)? = null,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    showActionRow: Boolean = true,
    onOpenBookmarkUsers: (() -> Unit)? = null,
    caption: @Composable () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 18.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier
                .padding(top = Spacing.mdPlus)
                .clip(AppShapes.cardSmall)
                .clickable(enabled = authorId != null) { authorId?.let(onOpenUser) }
                .padding(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            UserAvatar(
                name = authorName,
                avatarUrl = avatarUrl,
                modifier = Modifier.size(Sizes.s40),
            )
            Text(
                text = authorName.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FollowPillButton(
                isFollowed = isAuthorFollowed,
                enabled = !isAuthorFollowing,
                onClick = onToggleFollowAuthor,
                compact = true,
                followText = strings.follow,
                followedText = strings.followed,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StatMetricItem(
                icon = Icons.Filled.Visibility,
                value = views,
                label = strings.statView,
                modifier = Modifier.weight(1f),
                accent = SettingAccentBlue,
            )
            StatMetricItem(
                icon = Icons.Filled.Favorite,
                value = bookmarks,
                label = strings.statBookmark,
                modifier = Modifier.weight(1f),
                accent = SettingAccentPink,
                onClick = onOpenBookmarkUsers,
            )
            StatMetricItem(
                icon = Icons.Filled.Collections,
                value = "${pageCount}P",
                label = strings.statPages,
                modifier = Modifier.weight(1f),
                accent = SettingAccentAmber,
            )
        }
        DetailTags(illustId, allTags, strings.collapse, onSearchTag, Modifier.padding(top = Spacing.mdPlus))
        if (showActionRow) {
            ActionButtonsRow(
                illustId = illustId,
                isBookmarked = isBookmarked,
                isBookmarking = isBookmarking,
                onToggleBookmark = onToggleBookmark,
                onBookmarkLongClick = onBookmarkLongClick,
                onOpenViewer = { onOpenViewer(0) },
                onDownload = onDownload,
                onOpenComments = onOpenComments,
                strings = strings,
            )
        }
        caption()
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun ActionButtonsRow(
    illustId: Long,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)? = null,
    onOpenViewer: () -> Unit,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    strings: IllustDetailStrings,
) {
    val favoriteBounceScale = rememberFavoriteBounceScale(illustId, isBookmarked)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        VerticalActionButton(
            icon = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            label = if (isBookmarked) strings.bookmarked else strings.bookmark,
            active = isBookmarked,
            enabled = !isBookmarking,
            onClick = onToggleBookmark,
            onLongClick = onBookmarkLongClick,
            modifier = Modifier.weight(1f),
            activeIconTint = MaterialTheme.extendedColors.favorite,
            accent = MaterialTheme.extendedColors.favorite,
            iconModifier = Modifier.appTourTarget(AppTourTarget.ILLUST_ACTION_BOOKMARK).graphicsLayer {
                scaleX = favoriteBounceScale
                scaleY = favoriteBounceScale
            },
        )
        VerticalActionButton(
            icon = Icons.Filled.Fullscreen,
            iconModifier = Modifier.appTourTarget(AppTourTarget.ILLUST_ACTION_FULLSCREEN),
            label = strings.fullscreen,
            active = false,
            enabled = true,
            onClick = onOpenViewer,
            modifier = Modifier.weight(1f),
            accent = SettingAccentViolet,
        )
        VerticalActionButton(
            icon = Icons.Filled.Download,
            iconModifier = Modifier.appTourTarget(AppTourTarget.ILLUST_ACTION_DOWNLOAD),
            label = strings.download,
            active = false,
            enabled = true,
            onClick = onDownload,
            modifier = Modifier.weight(1f),
            accent = SettingAccentBlue,
        )
        VerticalActionButton(
            icon = Icons.Filled.ModeComment,
            label = strings.comments,
            active = false,
            enabled = true,
            onClick = onOpenComments,
            modifier = Modifier.weight(1f),
            accent = SettingAccentTeal,
        )
    }
}
