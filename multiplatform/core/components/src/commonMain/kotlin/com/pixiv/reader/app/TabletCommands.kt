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
import com.pixiv.reader.core.ui.component.command.CommandPaletteContent
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class CommandTarget(private val local: Boolean = false) {
    SEARCH, BOOKMARKS, DOWNLOADS(true), READ_LATER(true), HISTORY(true), WATCHLIST, NOTIFICATIONS,
    BLOCKED(true), COMIC, FANBOX;

    val page: Destination get() = when (this) {
        SEARCH -> Destination.Listing(Query(Feed.SEARCH))
        BOOKMARKS -> Destination.Listing(Query(Feed.BOOKMARKS))
        DOWNLOADS -> Destination.Downloads
        READ_LATER -> Destination.Listing(Query(Feed.LATER))
        HISTORY -> Destination.Listing(Query(Feed.HISTORY))
        WATCHLIST -> Destination.Listing(Query(Feed.WATCH_NOVELS))
        NOTIFICATIONS -> Destination.Listing(Query(Feed.NOTIFICATIONS))
        BLOCKED -> Destination.Settings("blocked")
        COMIC -> Destination.Listing(Query(Feed.COMIC))
        FANBOX -> Destination.Listing(Query(Feed.FANBOX))
    }

    val actionId = "cmd_" + name.lowercase()
    fun available(signedIn: Boolean) = signedIn || local
}

@Composable
fun AppCommandPalette(
    pages: PageActions,
    signedIn: Boolean,
    parseLink: (String) -> PixivLink?,
    onDismiss: () -> Unit,
    open: (Destination) -> Unit = pages.navigate,
    resolve: (String) -> Destination? = { null },
    extras: List<CommandAction> = emptyList(),
) {
    CommandPaletteContent(
        actions = tabletCommands(signedIn) { open(it.page) } + extras,
        signedIn = signedIn,
        parseLink = parseLink,
        onDismiss = onDismiss,
        onOpenIllust = pages::openIllust,
        onOpenNovel = pages::openNovel,
        onOpenUser = pages::openUser,
        onOpenSeries = pages::openSeries,
        onOpenMangaSeries = pages::openMangaSeries,
        onSearchKeyword = { text -> open(resolve(text) ?: Destination.Listing(Query(Feed.SEARCH, text))) },
    )
}

@Composable
private fun tabletCommands(signedIn: Boolean, open: (CommandTarget) -> Unit): List<CommandAction> {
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
