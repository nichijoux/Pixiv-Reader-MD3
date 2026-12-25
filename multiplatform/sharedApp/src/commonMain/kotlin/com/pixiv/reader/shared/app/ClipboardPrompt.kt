package com.pixiv.reader.shared.app

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.common.parse.ClipboardLinks
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.getString

/** 仅在用户主动开启后、收到窗口焦点时识别作品链接。只保留解析结果，不保留剪贴板原文。 */
@Composable
internal fun ClipboardPrompt(current: Destination?, enabled: Boolean) {
    val app = LocalApp.current
    val notices = LocalNotificationHostState.current ?: return
    val window = LocalWindowInfo.current
    val screen by rememberUpdatedState(current)
    val history = remember(app) { ClipboardLinks() }
    val active by rememberUpdatedState(enabled)
    LaunchedEffect(app, window, notices, enabled) {
        if (!enabled) return@LaunchedEffect
        val owner = app.accounts.state.value.generation
        fun allowed() = active && window.isWindowFocused && app.library.preferences.value.clipboardLinkPrompt &&
            app.accounts.state.value.generation == owner && app.accounts.state.value.active != null
        snapshotFlow { window.isWindowFocused }.collectLatest {
            val link = history.prompt(::allowed, app.actions::clipboardLink) { screen.sameTarget(it.destination()) }
                ?: return@collectLatest
            val target = link.destination()
            val text = when (link.type) {
                PixivLinkType.ILLUST -> getString(Res.string.clipboard_link_illust)
                PixivLinkType.NOVEL -> getString(Res.string.clipboard_link_novel)
                PixivLinkType.SERIES -> getString(Res.string.clipboard_link_series)
                PixivLinkType.MANGA_SERIES -> getString(Res.string.clipboard_link_manga_series)
                PixivLinkType.USER -> getString(Res.string.clipboard_link_user)
                PixivLinkType.TAG -> getString(Res.string.clipboard_link_tag, link.tag.orEmpty())
            }
            notices.show(text, actionText = getString(Res.string.clipboard_link_open)) {
                if (history.canOpen(link, allowed(), screen.sameTarget(target))) app.navigate(target)
            }
        }
    }
}
