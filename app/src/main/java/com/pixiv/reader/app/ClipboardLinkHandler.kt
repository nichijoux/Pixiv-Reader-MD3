package com.pixiv.reader.app

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.MutableState
import androidx.compose.ui.input.key.type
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

internal fun checkClipboardLink(
    context: Context,
    navController: NavHostController,
    notificationState: NotificationHostState,
    lastHandledClip: MutableState<String?>,
) {
    val text = readClipboardText(context) ?: return
    val link = PixivUrlParser.parse(text) ?: return
    if (text == lastHandledClip.value) return
    val currentEntry = navController.currentBackStackEntry
    val alreadyOnTarget = when (link.type) {
        PixivLinkType.ILLUST -> currentEntry?.destination?.hasRoute<IllustDestination>() == true &&
            currentEntry.toRoute<IllustDestination>().illustId == link.id
        PixivLinkType.NOVEL -> currentEntry?.destination?.hasRoute<NovelDestination>() == true &&
            currentEntry.toRoute<NovelDestination>().novelId == link.id
        PixivLinkType.SERIES -> currentEntry?.destination?.hasRoute<NovelSeriesDestination>() == true &&
            currentEntry.toRoute<NovelSeriesDestination>().seriesId == link.id
        PixivLinkType.MANGA_SERIES -> currentEntry?.destination?.hasRoute<MangaSeriesDestination>() == true &&
            currentEntry.toRoute<MangaSeriesDestination>().seriesId == link.id
        PixivLinkType.USER -> currentEntry?.destination?.hasRoute<UserDestination>() == true &&
            currentEntry.toRoute<UserDestination>().userId == link.id
        PixivLinkType.TAG -> false
    }
    if (alreadyOnTarget) {
        lastHandledClip.value = text
        return
    }
    val message = when (link.type) {
        PixivLinkType.ILLUST -> context.getString(R.string.clipboard_link_illust)
        PixivLinkType.NOVEL -> context.getString(R.string.clipboard_link_novel)
        PixivLinkType.SERIES -> context.getString(R.string.clipboard_link_series)
        PixivLinkType.MANGA_SERIES -> context.getString(R.string.clipboard_link_manga_series)
        PixivLinkType.USER -> context.getString(R.string.clipboard_link_user)
        PixivLinkType.TAG -> context.getString(R.string.clipboard_link_tag, link.tag.orEmpty())
    }
    // 展示一次即记住，避免用户忽略或划掉后每次回前台反复弹窗打扰
    lastHandledClip.value = text
    notificationState.show(
        text = message,
        type = NotificationType.Info,
        actionText = context.getString(R.string.clipboard_link_open),
        onAction = {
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

private fun readClipboardText(context: Context): String? {
    val clip =
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager) ?: return null
    val items = clip.primaryClip ?: return null
    for (i in 0 until items.itemCount) {
        val item = items.getItemAt(i) ?: continue
        val text = item.text?.toString()
        if (!text.isNullOrBlank()) return text
        // 部分 App 分享链接存在 uri 项而非 text 项
        val uriText = item.uri?.toString()
        if (!uriText.isNullOrBlank() && uriText.startsWith("http")) return uriText
    }
    return null
}
