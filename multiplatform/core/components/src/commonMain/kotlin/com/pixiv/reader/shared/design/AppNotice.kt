package com.pixiv.reader.shared.design

import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.ResourceNotice
import com.pixiv.reader.core.common.parse.ClipboardLinks
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.destination
import com.pixiv.reader.shared.sameTarget
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.StringResource

data class AppNotice(
    override val text: StringResource,
    override val type: MessageType,
    override val args: List<Any> = emptyList(),
    override val actionRes: StringResource? = null,
    override val onAction: (() -> Unit)? = null,
) : ResourceNotice<StringResource>

suspend fun ClipboardLinks.offerLink(
    notices: NotificationHostState,
    enabled: () -> Boolean,
    read: suspend () -> PixivLink?,
    current: () -> Destination?,
    open: (Destination) -> Unit,
    resolve: suspend (StringResource, List<Any>) -> String,
) {
    val link = prompt(enabled, read) { current().sameTarget(it.destination()) } ?: return
    val target = link.destination()
    val label = when (link.type) {
        PixivLinkType.ILLUST -> Res.string.clipboard_link_illust
        PixivLinkType.NOVEL -> Res.string.clipboard_link_novel
        PixivLinkType.SERIES -> Res.string.clipboard_link_series
        PixivLinkType.MANGA_SERIES -> Res.string.clipboard_link_manga_series
        PixivLinkType.USER -> Res.string.clipboard_link_user
        PixivLinkType.TAG -> Res.string.clipboard_link_tag
    }
    val notice = AppNotice(
        text = label,
        type = MessageType.INFO,
        args = if (link.type == PixivLinkType.TAG) listOf(link.tag.orEmpty()) else emptyList(),
        actionRes = Res.string.clipboard_link_open,
    ) {
        if (canOpen(link, enabled(), current().sameTarget(target))) open(target)
    }
    notices.show(notice, resolve)
}
