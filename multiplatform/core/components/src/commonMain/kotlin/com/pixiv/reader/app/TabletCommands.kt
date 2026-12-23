package com.pixiv.reader.app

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
import com.pixiv.reader.core.ui.component.command.CommandAction
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class CommandTarget {
    SEARCH, BOOKMARKS, DOWNLOADS, READ_LATER, HISTORY, WATCHLIST, NOTIFICATIONS, BLOCKED, COMIC, FANBOX,
}

@Composable
fun tabletCommands(open: (CommandTarget) -> Unit): List<CommandAction> =
    listOf(
        CommandAction(
            id = "cmd_search",
            title = stringResource(Res.string.cmd_nav_search),
            icon = Icons.Filled.Search,
            keywords = "search discover find 发现 搜索",
            onRun = { open(CommandTarget.SEARCH) },
        ),
        CommandAction(
            id = "cmd_bookmarks",
            title = stringResource(Res.string.cmd_nav_bookmarks),
            icon = Icons.Filled.Favorite,
            keywords = "bookmark favorite 收藏",
            onRun = { open(CommandTarget.BOOKMARKS) },
        ),
        CommandAction(
            id = "cmd_downloads",
            title = stringResource(Res.string.cmd_nav_downloads),
            icon = Icons.Filled.Download,
            keywords = "download offline 下载 离线",
            onRun = { open(CommandTarget.DOWNLOADS) },
        ),
        CommandAction(
            id = "cmd_read_later",
            title = stringResource(Res.string.cmd_nav_read_later),
            icon = Icons.Filled.Schedule,
            keywords = "read later 稍后再看",
            onRun = { open(CommandTarget.READ_LATER) },
        ),
        CommandAction(
            id = "cmd_history",
            title = stringResource(Res.string.cmd_nav_history),
            icon = Icons.Filled.History,
            keywords = "history 历史",
            onRun = { open(CommandTarget.HISTORY) },
        ),
        CommandAction(
            id = "cmd_watchlist",
            title = stringResource(Res.string.cmd_nav_watchlist),
            icon = Icons.Filled.Bookmark,
            keywords = "watchlist 追更",
            onRun = { open(CommandTarget.WATCHLIST) },
        ),
        CommandAction(
            id = "cmd_notifications",
            title = stringResource(Res.string.cmd_nav_notifications),
            icon = Icons.Filled.Notifications,
            keywords = "notification message 通知 消息",
            onRun = { open(CommandTarget.NOTIFICATIONS) },
        ),
        CommandAction(
            id = "cmd_blocked",
            title = stringResource(Res.string.cmd_nav_blocked),
            icon = Icons.Filled.Block,
            keywords = "block mute filter 屏蔽 过滤",
            onRun = { open(CommandTarget.BLOCKED) },
        ),
        CommandAction(
            id = "cmd_comic",
            title = "pixiv COMIC",
            icon = Icons.AutoMirrored.Filled.MenuBook,
            keywords = "comic 漫画",
            onRun = { open(CommandTarget.COMIC) },
        ),
        CommandAction(
            id = "cmd_fanbox",
            title = "FANBOX",
            icon = Icons.Filled.Star,
            keywords = "fanbox 赞助",
            onRun = { open(CommandTarget.FANBOX) },
        ),
    )
