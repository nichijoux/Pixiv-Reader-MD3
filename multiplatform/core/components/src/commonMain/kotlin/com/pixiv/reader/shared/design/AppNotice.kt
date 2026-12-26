package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.common.parse.NavigationOwner
import kotlinx.coroutines.flow.collectLatest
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

private val clipboardLinksSaver = listSaver<ClipboardLinks, Any>(
    save = { prompts -> prompts.last?.let { listOf(it.type.name, it.id, it.tag.orEmpty()) }.orEmpty() },
    restore = { values ->
        val type = PixivLinkType.entries.find { it.name == values.getOrNull(0) }
        val id = values.getOrNull(1) as? Long
        ClipboardLinks(if (type == null || id == null) null else
            PixivLink(type, id, (values.getOrNull(2) as? String)?.takeIf(String::isNotBlank)))
    },
)

// 只记住解析出的目标。恢复焦点与点击通知时都重新检查会话、页面及宿主权限。
@Composable
fun ClipboardPrompt(
    owner: NavigationOwner,
    enabled: Boolean,
    notices: NotificationHostState,
    current: () -> Boolean,
    read: suspend () -> PixivLink?,
    screen: () -> Destination?,
    open: (Destination) -> Unit,
    resolve: suspend (StringResource, List<Any>) -> String,
    whenActive: suspend (suspend () -> Unit) -> Unit = { it() },
) {
    val window = LocalWindowInfo.current
    val history = rememberSaveable(owner, saver = clipboardLinksSaver) { ClipboardLinks() }
    val visible by rememberUpdatedState(screen)
    val allowed by rememberUpdatedState(enabled && owner.signedIn)
    LaunchedEffect(owner, enabled, window, notices) {
        if (!allowed) return@LaunchedEffect
        fun ready() = allowed && current() && window.isWindowFocused
        snapshotFlow { window.isWindowFocused }.collectLatest { focused ->
            if (focused) whenActive {
                history.offerLink(notices, ::ready, read, { visible() }, open, resolve)
            }
        }
    }
}

private suspend fun ClipboardLinks.offerLink(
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
