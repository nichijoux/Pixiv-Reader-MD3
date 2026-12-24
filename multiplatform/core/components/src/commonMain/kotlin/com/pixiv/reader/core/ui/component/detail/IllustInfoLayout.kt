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
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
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
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.ui.component.card.StatMetricItem
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.component.input.VerticalActionButton
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.floatingDetailActionsEnabled
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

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
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    paneActions: List<DetailBottomAction>,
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
        if (!floatingDetailActionsEnabled && paneActions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                paneActions.forEach { action ->
                    val target = action.tourTarget?.let { Modifier.appTourTarget(it) } ?: Modifier
                    VerticalActionButton(
                        icon = action.icon,
                        label = action.label,
                        active = action.active,
                        enabled = action.enabled,
                        onClick = action.onClick,
                        onLongClick = action.onLongClick,
                        modifier = Modifier.weight(1f),
                        activeIconTint = action.activeIconTint,
                        accent = action.accent,
                        iconModifier = target.then(action.iconModifier),
                    )
                }
            }
        }
        caption()
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun illustDetailActions(
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    isPrivateBookmark: Boolean,
    favoriteScale: Float,
    seriesWatchlistState: ToggleUiState,
    onToggleWatchlist: (() -> Unit)?,
    onToggleBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)?,
    onFullscreen: () -> Unit,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    paneStrings: IllustDetailStrings? = null,
): List<DetailBottomAction> {
    val inline = paneStrings != null && !floatingDetailActionsEnabled
    val favorite = MaterialTheme.extendedColors.favorite
    val bookmark = DetailBottomAction(
        icon = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        label = when {
            isBookmarked && isPrivateBookmark -> stringResource(Res.string.bookmark_private_cd)
            isBookmarked -> paneStrings?.bookmarked ?: stringResource(Res.string.illust_bookmarked)
            else -> paneStrings?.bookmark ?: stringResource(Res.string.illust_menu_bookmark)
        },
        active = isBookmarked,
        enabled = !isBookmarking,
        accent = favorite,
        activeIconTint = favorite,
        iconModifier = Modifier.graphicsLayer {
            scaleX = favoriteScale
            scaleY = favoriteScale
        },
        tourTarget = AppTourTarget.ILLUST_ACTION_BOOKMARK,
        onLongClick = onBookmarkLongClick,
        onClick = onToggleBookmark,
    )
    val fullscreen = DetailBottomAction(
        icon = Icons.Filled.Fullscreen,
        label = paneStrings?.fullscreen ?: stringResource(Res.string.illust_action_fullscreen),
        accent = SettingAccentViolet,
        tourTarget = AppTourTarget.ILLUST_ACTION_FULLSCREEN,
        onClick = onFullscreen,
    )
    return buildList {
        if (inline) add(bookmark)
        add(fullscreen)
        if (!inline) add(bookmark)
        if (!inline && onToggleWatchlist != null) {
            add(
                DetailBottomAction(
                    icon = if (seriesWatchlistState.isOn) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
                    label = stringResource(
                        if (seriesWatchlistState.isOn) Res.string.illust_watchlisted else Res.string.illust_watchlist,
                    ),
                    active = seriesWatchlistState.isOn,
                    enabled = !seriesWatchlistState.inFlight,
                    accent = SettingAccentAmber,
                    onClick = onToggleWatchlist,
                ),
            )
        }
        add(
            DetailBottomAction(
                icon = Icons.Filled.Download,
                label = paneStrings?.download ?: stringResource(Res.string.illust_cd_download),
                accent = SettingAccentBlue,
                tourTarget = AppTourTarget.ILLUST_ACTION_DOWNLOAD,
                onClick = onDownload,
            ),
        )
        add(
            DetailBottomAction(
                icon = Icons.Filled.ModeComment,
                label = paneStrings?.comments ?: stringResource(Res.string.illust_cd_comments),
                accent = SettingAccentTeal,
                onClick = onOpenComments,
            ),
        )
    }
}
