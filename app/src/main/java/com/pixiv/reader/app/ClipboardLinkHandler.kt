package com.pixiv.reader.app

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.saveable.listSaver
import com.pixiv.reader.core.common.parse.ClipboardLinks
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.app.navigation.AppNavigator
import com.pixiv.reader.app.navigation.currentPage
import com.pixiv.reader.shared.design.androidResourceId
import com.pixiv.reader.shared.design.offerLink
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState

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
    navigator: AppNavigator,
    notificationState: NotificationHostState,
    history: ClipboardLinks,
    enabled: () -> Boolean,
) {
    history.offerLink(
        notices = notificationState,
        enabled = enabled,
        read = { readClipboardLink(context) },
        current = { navigator.nav.currentBackStackEntry?.currentPage() },
        open = navigator::command,
    ) { id, args ->
        if (args.isEmpty()) context.getString(id.androidResourceId())
        else context.getString(id.androidResourceId(), *args.toTypedArray())
    }
}

private fun readClipboardLink(context: Context): PixivLink? {
    val clip =
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager) ?: return null
    val items = clip.primaryClip ?: return null
    for (i in 0 until items.itemCount) {
        val item = items.getItemAt(i) ?: continue
        val text = item.text?.toString() ?: item.uri?.toString() ?: continue
        PixivUrlParser.clipboard(text)?.let { return it }
    }
    return null
}
