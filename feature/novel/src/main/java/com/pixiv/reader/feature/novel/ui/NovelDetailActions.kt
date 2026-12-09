package com.pixiv.reader.feature.novel.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ExportState
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.detail.rememberFavoriteBounceScale
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.layout.DetailActionBottomBar
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.feature.novel.R

@Composable
internal fun NovelActions(
    exportState: ExportState,
    onRead: () -> Unit,
    progressPercentage: Int? = null,
) {
    Column(modifier = Modifier.padding(Spacing.lg)) {
        val pct = progressPercentage?.takeIf { it in 1..99 }
        val readLabel = if (pct != null) {
            stringResource(R.string.novel_continue_reading_pct, pct)
        } else {
            stringResource(R.string.novel_start_reading)
        }
        Button(
            onClick = onRead, modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                Icons.Filled.AutoStories,
                contentDescription = null,
                modifier = Modifier.size(Sizes.s18)
            )
            Text(
                text = readLabel,
                style = novelReadButtonStyle(),
                modifier = Modifier.padding(start = Spacing.xsPlus),
            )
        }
        if (exportState is ExportState.Running && exportState.status.isNotBlank()) {
            Text(
                text = exportState.status,
                style = novelMetaStyle(),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
    }
}

/** 私密收藏经长按菜单设置。 */
enum class BookmarkPrivacy {
    NONE,
    PUBLIC,
    PRIVATE,
}

@Composable
internal fun NovelActionBar(
    novelId: Long,
    seriesId: Long?,
    privacy: BookmarkPrivacy,
    isBookmarking: Boolean,
    isWatchlisted: Boolean,
    isWatchlisting: Boolean,
    downloading: Boolean,
    onBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)? = null,
    onWatchlist: () -> Unit,
    onDownload: () -> Unit,
    onComments: () -> Unit,
    visible: Boolean = true,
    style: BottomNavBarStyle = LocalBottomNavBarStyle.current,
    navigationBarInset: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val favoriteScale = rememberFavoriteBounceScale(novelId, privacy != BookmarkPrivacy.NONE)
    val favoriteTint = MaterialTheme.extendedColors.favorite
    val actions = buildList {
        add(
            DetailBottomAction(
                icon = if (privacy != BookmarkPrivacy.NONE) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                label = when (privacy) {
                    BookmarkPrivacy.PRIVATE -> stringResource(CoreUiR.string.bookmark_private_cd)
                    BookmarkPrivacy.PUBLIC -> stringResource(R.string.novel_bookmarked)
                    BookmarkPrivacy.NONE -> stringResource(R.string.novel_bookmark)
                },
                active = privacy != BookmarkPrivacy.NONE,
                enabled = !isBookmarking,
                accent = favoriteTint,
                activeIconTint = favoriteTint,
                iconModifier = Modifier.graphicsLayer {
                    scaleX = favoriteScale
                    scaleY = favoriteScale
                },
                tourTarget = AppTourTarget.NOVEL_DETAIL_BOOKMARK,
                onLongClick = onBookmarkLongClick,
                onClick = onBookmark,
            ),
        )
        if (seriesId != null && seriesId > 0L) {
            add(
                DetailBottomAction(
                    icon = if (isWatchlisted) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
                    label = if (isWatchlisted) {
                        stringResource(R.string.novel_watchlisted)
                    } else {
                        stringResource(R.string.novel_watch)
                    },
                    active = isWatchlisted,
                    enabled = !isWatchlisting,
                    accent = SettingAccentAmber,
                    tourTarget = AppTourTarget.NOVEL_DETAIL_WATCHLIST,
                    onClick = onWatchlist,
                ),
            )
        }
        add(
            DetailBottomAction(
                icon = Icons.Filled.Download,
                label = stringResource(R.string.novel_download),
                enabled = !downloading,
                accent = SettingAccentBlue,
                tourTarget = AppTourTarget.NOVEL_DETAIL_DOWNLOAD,
                onClick = onDownload,
            ),
        )
        add(
            DetailBottomAction(
                icon = Icons.Filled.ModeComment,
                label = stringResource(R.string.novel_comment_button),
                accent = SettingAccentTeal,
                onClick = onComments,
            ),
        )
    }
    DetailActionBottomBar(
        actions = actions,
        visible = visible,
        style = style,
        navigationBarInset = navigationBarInset,
        modifier = modifier,
    )
}
