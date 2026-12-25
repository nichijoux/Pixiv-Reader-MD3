package com.pixiv.reader.app

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.saveable.listSaver
import com.pixiv.reader.core.common.parse.ClipboardLinks
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.app.navigation.ReaderDestination
import com.pixiv.reader.app.navigation.ViewerDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.pixiv.reader.app.navigation.AppNavigator
import com.pixiv.reader.app.navigation.IllustDestination
import com.pixiv.reader.app.navigation.NovelDestination
import com.pixiv.reader.app.navigation.NovelSeriesDestination
import com.pixiv.reader.app.navigation.MangaSeriesDestination
import com.pixiv.reader.app.navigation.UserDestination
import androidx.navigation.NavHostController
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType

internal val clipboardLinksSaver = listSaver<ClipboardLinks, Any>(
    save = { prompts -> prompts.last?.let { listOf(it.type.name, it.id, it.tag.orEmpty()) }.orEmpty() },
    restore = { values ->
        val type = PixivLinkType.entries.find { it.name == values.getOrNull(0) }
        val id = values.getOrNull(1) as? Long
        ClipboardLinks(if (type == null || id == null) null else
            PixivLink(type, id, (values.getOrNull(2) as? String)?.takeIf(String::isNotBlank)))
    },
)

internal suspend fun checkClipboardLink(
    context: Context,
    navController: NavHostController,
    notificationState: NotificationHostState,
    history: ClipboardLinks,
    enabled: () -> Boolean,
) {
    fun onTarget(link: PixivLink): Boolean {
        val current = navController.currentBackStackEntry ?: return false
        val route = current.destination
        return when (link.type) {
            PixivLinkType.ILLUST -> route.hasRoute<IllustDestination>() && current.toRoute<IllustDestination>().illustId == link.id ||
                route.hasRoute<ViewerDestination>() && current.toRoute<ViewerDestination>().illustId == link.id
            PixivLinkType.NOVEL -> route.hasRoute<NovelDestination>() && current.toRoute<NovelDestination>().novelId == link.id ||
                route.hasRoute<ReaderDestination>() && current.toRoute<ReaderDestination>().novelId == link.id
            PixivLinkType.SERIES -> route.hasRoute<NovelSeriesDestination>() && current.toRoute<NovelSeriesDestination>().seriesId == link.id
            PixivLinkType.MANGA_SERIES -> route.hasRoute<MangaSeriesDestination>() && current.toRoute<MangaSeriesDestination>().seriesId == link.id
            PixivLinkType.USER -> route.hasRoute<UserDestination>() && current.toRoute<UserDestination>().userId == link.id
            PixivLinkType.TAG -> current.arguments?.getString("search") == link.tag
        }
    }
    val link = history.prompt(enabled, { readClipboardLink(context) }, ::onTarget) ?: return
    val message = when (link.type) {
        PixivLinkType.ILLUST -> context.getString(R.string.clipboard_link_illust)
        PixivLinkType.NOVEL -> context.getString(R.string.clipboard_link_novel)
        PixivLinkType.SERIES -> context.getString(R.string.clipboard_link_series)
        PixivLinkType.MANGA_SERIES -> context.getString(R.string.clipboard_link_manga_series)
        PixivLinkType.USER -> context.getString(R.string.clipboard_link_user)
        PixivLinkType.TAG -> context.getString(R.string.clipboard_link_tag, link.tag.orEmpty())
    }
    notificationState.show(
        text = message,
        type = NotificationType.Info,
        actionText = context.getString(R.string.clipboard_link_open),
        onAction = {
            if (!history.canOpen(link, enabled(), onTarget(link))) return@show
            val navigator = AppNavigator(navController)
            when (link.type) {
                PixivLinkType.ILLUST -> navigator.openIllust(link.id)
                PixivLinkType.NOVEL -> navigator.openNovel(link.id)
                PixivLinkType.SERIES -> navigator.openSeries(link.id)
                PixivLinkType.MANGA_SERIES -> navigator.openMangaSeries(link.id)
                PixivLinkType.USER -> navigator.openUser(link.id)
                PixivLinkType.TAG -> navController.navigate("main?search=${Uri.encode(link.tag.orEmpty())}")
            }
        },
    )
}

private fun readClipboardLink(context: Context): PixivLink? {
    val clip =
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager) ?: return null
    val items = clip.primaryClip ?: return null
    for (i in 0 until items.itemCount) {
        val item = items.getItemAt(i) ?: continue
        val text = item.text?.toString() ?: item.uri?.toString() ?: continue
        if (text.length <= 4096) PixivUrlParser.parse(text)?.let { return it }
    }
    return null
}
