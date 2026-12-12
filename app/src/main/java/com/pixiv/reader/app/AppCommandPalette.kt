package com.pixiv.reader.app

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.app.navigation.AppNavigator
import com.pixiv.reader.core.ui.component.command.CommandAction
import com.pixiv.reader.core.ui.component.command.CommandPaletteDialog

@Composable
internal fun AppCommandPalette(
    navigator: AppNavigator,
    onDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    val navController = navigator.nav
    val cmdActions = listOf(
        CommandAction(
            id = "cmd_search",
            title = stringResource(R.string.cmd_nav_search),
            icon = Icons.Filled.Search,
            keywords = "search discover find 发现 搜索",
            onRun = { navController.navigate("main?search=") { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_bookmarks",
            title = stringResource(R.string.cmd_nav_bookmarks),
            icon = Icons.Filled.Favorite,
            keywords = "bookmark favorite 收藏",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_BOOKMARKS) { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_downloads",
            title = stringResource(R.string.cmd_nav_downloads),
            icon = Icons.Filled.Download,
            keywords = "download offline 下载 离线",
            onRun = onDownloads,
        ),
        CommandAction(
            id = "cmd_read_later",
            title = stringResource(R.string.cmd_nav_read_later),
            icon = Icons.Filled.Schedule,
            keywords = "read later 稍后再看",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_READ_LATER) { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_history",
            title = stringResource(R.string.cmd_nav_history),
            icon = Icons.Filled.History,
            keywords = "history 历史",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_HISTORY) { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_watchlist",
            title = stringResource(R.string.cmd_nav_watchlist),
            icon = Icons.Filled.Bookmark,
            keywords = "watchlist 追更",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_WATCHLIST) { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_notifications",
            title = stringResource(R.string.cmd_nav_notifications),
            icon = Icons.Filled.Notifications,
            keywords = "notification message 通知 消息",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_NOTIFICATION) { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_blocked",
            title = stringResource(R.string.cmd_nav_blocked),
            icon = Icons.Filled.Block,
            keywords = "block mute filter 屏蔽 过滤",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_BLOCKED) { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_comic",
            title = stringResource(R.string.cmd_nav_comic),
            icon = Icons.AutoMirrored.Filled.MenuBook,
            keywords = "comic 漫画",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_COMIC_HOME) { launchSingleTop = true } },
        ),
        CommandAction(
            id = "cmd_fanbox",
            title = stringResource(R.string.cmd_nav_fanbox),
            icon = Icons.Filled.Star,
            keywords = "fanbox 赞助",
            onRun = { navController.navigate(com.pixiv.reader.app.navigation.ROUTE_FANBOX_HOME) { launchSingleTop = true } },
        ),
    )
    CommandPaletteDialog(
        actions = cmdActions,
        onDismiss = onDismiss,
        onOpenIllust = navigator::openIllust,
        onOpenNovel = navigator::openNovel,
        onOpenUser = navigator::openUser,
        onOpenSeries = navigator::openSeries,
        onOpenMangaSeries = navigator::openMangaSeries,
        onSearchKeyword = { kw -> navController.navigate("main?search=${Uri.encode(kw)}") },
    )
}
