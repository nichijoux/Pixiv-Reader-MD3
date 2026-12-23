package com.pixiv.reader.shared.app

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.getString

/** 仅在用户主动开启后、收到窗口焦点时识别作品链接。只保留解析结果，不保留剪贴板原文。 */
@Composable
internal fun ClipboardPrompt(current: Destination?) {
    val app = LocalApp.current
    val notices = LocalNotificationHostState.current ?: return
    val window = LocalWindowInfo.current
    val screen by rememberUpdatedState(current)
    LaunchedEffect(app, window, notices) {
        var last: PixivLink? = null
        snapshotFlow { window.isWindowFocused }.collectLatest { focused ->
            if (!focused) return@collectLatest
            val link = app.actions.clipboardLink() ?: return@collectLatest
            if (link == last) return@collectLatest
            last = link
            val target = link.destination()
            if (screen.sameTarget(target)) return@collectLatest
            val text = when (link.type) {
                PixivLinkType.ILLUST -> getString(Res.string.clipboard_link_illust)
                PixivLinkType.NOVEL -> getString(Res.string.clipboard_link_novel)
                PixivLinkType.SERIES -> getString(Res.string.clipboard_link_series)
                PixivLinkType.MANGA_SERIES -> getString(Res.string.clipboard_link_manga_series)
                PixivLinkType.USER -> getString(Res.string.clipboard_link_user)
                PixivLinkType.TAG -> getString(Res.string.clipboard_link_tag, link.tag.orEmpty())
            }
            notices.show(text, actionText = getString(Res.string.clipboard_link_open)) {
                if (app.library.preferences.value.clipboardLinkPrompt && !screen.sameTarget(target)) app.navigate(target)
            }
        }
    }
}
