package com.pixiv.reader.shared.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import com.pixiv.reader.app.CommandTarget
import com.pixiv.reader.app.tabletCommands
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.ui.component.command.CommandAction
import com.pixiv.reader.core.ui.component.command.CommandPaletteContent
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Commands(signedIn: Boolean, close: () -> Unit) {
    val app = LocalApp.current
    fun open(type: PixivLinkType, id: Long) = app.navigate(PixivLink(type, id).destination())
    val commands = tabletCommands(signedIn) { target ->
        app.navigate(when (target) {
            CommandTarget.SEARCH -> Destination.Listing(Query(Feed.SEARCH))
            CommandTarget.BOOKMARKS -> Destination.Listing(Query(Feed.BOOKMARKS))
            CommandTarget.DOWNLOADS -> Destination.Downloads
            CommandTarget.READ_LATER -> Destination.Listing(Query(Feed.LATER))
            CommandTarget.HISTORY -> Destination.Listing(Query(Feed.HISTORY))
            CommandTarget.WATCHLIST -> Destination.Listing(Query(Feed.WATCH_NOVELS))
            CommandTarget.NOTIFICATIONS -> Destination.Listing(Query(Feed.NOTIFICATIONS))
            CommandTarget.BLOCKED -> Destination.Settings("blocked")
            CommandTarget.COMIC -> Destination.Listing(Query(Feed.COMIC))
            CommandTarget.FANBOX -> Destination.Listing(Query(Feed.FANBOX))
        })
    }
    val desktop = listOf(
        CommandAction("cmd_settings", stringResource(Res.string.me_section_settings),
            icon = Icons.Filled.Settings, keywords = "settings 设置") { app.navigate(Destination.Settings()) },
        CommandAction("cmd_open", stringResource(Res.string.desktop_choose_file),
            icon = Icons.Filled.FolderOpen, keywords = "open file 打开 本地", shortcut = "Ctrl+O") {
            app.runTask { app.actions.chooseDocument()?.let(app.navigate) }
        },
    )
    CommandPaletteContent(
        actions = commands + desktop,
        signedIn = signedIn,
        parseLink = app.actions::parseLink,
        onDismiss = close,
        onOpenIllust = { open(PixivLinkType.ILLUST, it) },
        onOpenNovel = { open(PixivLinkType.NOVEL, it) },
        onOpenUser = { open(PixivLinkType.USER, it) },
        onOpenSeries = { open(PixivLinkType.SERIES, it) },
        onOpenMangaSeries = { open(PixivLinkType.MANGA_SERIES, it) },
        onSearchKeyword = { word ->
            app.navigate(app.actions.resolveLink(word) ?: Destination.Listing(Query(Feed.SEARCH, text = word)))
        },
    )
}
