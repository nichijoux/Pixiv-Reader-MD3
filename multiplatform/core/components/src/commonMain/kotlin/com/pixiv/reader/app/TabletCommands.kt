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
import androidx.compose.ui.graphics.vector.ImageVector
import com.pixiv.reader.core.ui.component.command.CommandAction
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class CommandTarget(private val local: Boolean = false) {
    SEARCH, BOOKMARKS, DOWNLOADS(true), READ_LATER(true), HISTORY(true), WATCHLIST, NOTIFICATIONS,
    BLOCKED(true), COMIC, FANBOX;

    val actionId = "cmd_" + name.lowercase()
    fun available(signedIn: Boolean) = signedIn || local
}

@Composable
fun tabletCommands(signedIn: Boolean, open: (CommandTarget) -> Unit): List<CommandAction> {
    fun CommandTarget.action(title: String, icon: ImageVector, keywords: String): CommandAction? =
        if (available(signedIn)) CommandAction(actionId, title, icon = icon, keywords = keywords) { open(this) }
        else null

    return listOfNotNull(
        CommandTarget.SEARCH.action(
            title = stringResource(Res.string.cmd_nav_search),
            icon = Icons.Filled.Search,
            keywords = "search discover find 发现 搜索",
        ),
        CommandTarget.BOOKMARKS.action(
            title = stringResource(Res.string.cmd_nav_bookmarks),
            icon = Icons.Filled.Favorite,
            keywords = "bookmark favorite 收藏",
        ),
        CommandTarget.DOWNLOADS.action(
            title = stringResource(Res.string.cmd_nav_downloads),
            icon = Icons.Filled.Download,
            keywords = "download offline 下载 离线",
        ),
        CommandTarget.READ_LATER.action(
            title = stringResource(Res.string.cmd_nav_read_later),
            icon = Icons.Filled.Schedule,
            keywords = "read later 稍后再看",
        ),
        CommandTarget.HISTORY.action(
            title = stringResource(Res.string.cmd_nav_history),
            icon = Icons.Filled.History,
            keywords = "history 历史",
        ),
        CommandTarget.WATCHLIST.action(
            title = stringResource(Res.string.cmd_nav_watchlist),
            icon = Icons.Filled.Bookmark,
            keywords = "watchlist 追更",
        ),
        CommandTarget.NOTIFICATIONS.action(
            title = stringResource(Res.string.cmd_nav_notifications),
            icon = Icons.Filled.Notifications,
            keywords = "notification message 通知 消息",
        ),
        CommandTarget.BLOCKED.action(
            title = stringResource(Res.string.cmd_nav_blocked),
            icon = Icons.Filled.Block,
            keywords = "block mute filter 屏蔽 过滤",
        ),
        CommandTarget.COMIC.action(
            title = "pixiv COMIC",
            icon = Icons.AutoMirrored.Filled.MenuBook,
            keywords = "comic 漫画",
        ),
        CommandTarget.FANBOX.action(
            title = "FANBOX",
            icon = Icons.Filled.Star,
            keywords = "fanbox 赞助",
        ),
    )
}
