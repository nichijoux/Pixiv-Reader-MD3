package com.pixiv.reader.feature.illust

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.shared.design.ReverseSearchMenu as ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.BottomBarPanelAction
import com.pixiv.reader.core.ui.component.layout.BottomBarPanelState
import com.pixiv.reader.core.ui.component.layout.DetailActionBottomBar
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun IllustTitleBar(
    onBack: () -> Unit,
    sessionIndex: Int,
    sessionSize: Int,
    panelState: BottomBarPanelState,
    menuExpanded: Boolean,
    onMenuChange: (Boolean) -> Unit,
    loaded: Boolean,
    isAnimated: Boolean,
    isBookmarked: Boolean,
    reverseImageUrl: String?,
    onDownload: (UgoiraExportFormat) -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenBookmarkSettings: () -> Unit,
) {
    BackTopAppBar(
        title = stringResource(Res.string.illust_title),
        onBack = onBack,
        actions = {
            if (sessionSize > 1) {
                Text(
                    text = "${sessionIndex + 1} / ${sessionSize}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = Spacing.xs),
                )
            }
            Box {
                IconButton(
                    onClick = {
                        panelState.dismiss()
                        onMenuChange(true)
                    },
                    modifier = Modifier.appTourTarget(
                        target = AppTourTarget.ILLUST_MORE_MENU,
                        shape = RevealShape.Circle,
                        padding = PaddingValues(4.dp),
                    ),
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(Res.string.illust_cd_more)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuChange(false) },
                    // 全 App 统一浮层：高圆角 + 抬高一层容器色
                    shape = AppShapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    IllustDownloadMenuItems(
                        isAnimated = isAnimated,
                        enabled = loaded,
                        onDismiss = { onMenuChange(false) },
                        onDownload = onDownload,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (isBookmarked) Res.string.illust_menu_unbookmark else Res.string.illust_menu_bookmark)) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = null,
                            )
                        },
                        onClick = { onMenuChange(false); onToggleBookmark() },
                    )
                    IllustBookmarkSettingsMenuItem(
                        enabled = loaded,
                        onOpen = {
                            onMenuChange(false)
                            onOpenBookmarkSettings()
                        },
                    )
                    ReverseSearchMenuItems(imageUrl = reverseImageUrl, onDismiss = { onMenuChange(false) })
                }
            }
        },
    )
}

@Composable
fun IllustActionBar(
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    isPrivateBookmark: Boolean,
    favoriteScale: Float,
    seriesId: Long?,
    seriesWatchlistState: ToggleUiState,
    pageCount: Int,
    currentPage: Int,
    isAnimated: Boolean,
    reverseImageUrl: String?,
    panelState: BottomBarPanelState,
    visible: Boolean,
    quickActionsEnabled: Boolean,
    onSelectPage: (Int) -> Unit,
    onFullscreen: () -> Unit,
    onOpenBookmarkSettings: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onDownload: (UgoiraExportFormat) -> Unit,
    onOpenComments: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val favoriteTint = MaterialTheme.extendedColors.favorite
    val actions = buildList {
        add(
            DetailBottomAction(
                icon = Icons.Filled.Fullscreen,
                label = stringResource(Res.string.illust_action_fullscreen),
                accent = SettingAccentViolet,
                tourTarget = AppTourTarget.ILLUST_ACTION_FULLSCREEN,
                onClick = onFullscreen,
            ),
        )
        add(
            DetailBottomAction(
                icon = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                label = stringResource(
                    when {
                        isBookmarked && isPrivateBookmark -> Res.string.bookmark_private_cd
                        isBookmarked -> Res.string.illust_bookmarked
                        else -> Res.string.illust_menu_bookmark
                    },
                ),
                active = isBookmarked,
                enabled = !isBookmarking,
                accent = favoriteTint,
                activeIconTint = favoriteTint,
                iconModifier = Modifier.graphicsLayer {
                    scaleX = favoriteScale
                    scaleY = favoriteScale
                },
                tourTarget = AppTourTarget.ILLUST_ACTION_BOOKMARK,
                onLongClick = onOpenBookmarkSettings,
                onClick = onToggleBookmark,
            ),
        )
        if (seriesId != null) {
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
                label = stringResource(Res.string.illust_cd_download),
                accent = SettingAccentBlue,
                tourTarget = AppTourTarget.ILLUST_ACTION_DOWNLOAD,
                onClick = { onDownload(UgoiraExportFormat.MP4) },
            ),
        )
        add(
            DetailBottomAction(
                icon = Icons.Filled.ModeComment,
                label = stringResource(Res.string.illust_cd_comments),
                accent = SettingAccentTeal,
                onClick = onOpenComments,
            ),
        )
    }
    val tourVisible = LocalAppTourRevealState.current?.isVisible == true
    val panelAction = if (tourVisible) null else BottomBarPanelAction(
        icon = Icons.Filled.MoreVert,
        labelRes = Res.string.illust_quick_actions,
        enabled = visible && quickActionsEnabled,
    ) { enabled, dismiss ->
        IllustQuickActions(
            pageCount = pageCount,
            currentPage = currentPage,
            isAnimated = isAnimated,
            reverseImageUrl = reverseImageUrl,
            enabled = enabled,
            onSelectPage = onSelectPage,
            onOpenBookmarkSettings = onOpenBookmarkSettings,
            onDownload = onDownload,
            onDismiss = dismiss,
        )
    }
    DetailActionBottomBar(
        actions = actions,
        visible = visible || tourVisible,
        style = LocalBottomNavBarStyle.current,
        modifier = modifier,
        panelAction = panelAction,
        panelState = panelState,
    )
}
