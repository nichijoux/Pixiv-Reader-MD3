package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.CardHost
import com.pixiv.reader.core.ui.component.actions.CardSession
import com.pixiv.reader.core.ui.component.actions.QuickBookmarks
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun Modifier.contextMenu(enabled: Boolean, open: () -> Unit): Modifier {
    if (!enabled) return this
    val current by rememberUpdatedState(open)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    current()
                }
            }
        }
    }
}

internal val LocalCards = CardHost<Work>()

@Composable
fun DesktopCardHost(page: Any, content: @Composable () -> Unit) {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val marks = app.relations.marks.collectAsState()
    val follows = app.relations.followStates.collectAsState()
    val scope = rememberCoroutineScope()
    val cards = remember(app, page, account.connectionVersion) {
        lateinit var quick: QuickBookmarks
        quick = QuickBookmarks(scope, app.relations, { app.library.preferences.value.privateFavorites }, app.catalog::bookmarkTags) {
            app.failure(it)
            quick.close()
        }
        CardSession<Work>(
            quick,
            marks = marks, follows = follows, scope = app.controls.scope, writeFailed = { app.failure(it) },
            onBlocked = { app.message(Res.string.card_msg_blocked_no_detail) },
            signedIn = { app.accounts.state.value.active != null },
            canFollow = { it != app.accounts.state.value.active?.uid },
        )
    }
    DisposableEffect(cards) { onDispose { cards.quick.close() } }
    var download by remember(cards) { mutableStateOf<Work?>(null) }
    LocalCards.Provide(
        cards = cards, lookupLater = app.library::isLater,
        notification = LocalNotificationHostState.current, copiedType = NotificationType.Success,
        changeLater = { row, enabled -> app.changeLater(row.work, enabled) },
        changeFilter = app.localActions::filter,
        copy = { _, text -> app.actions.copy(text) },
        share = { text ->
            app.actions.copy(text)
            app.message(Res.string.desktop_share_ready)
        },
        download = { row, _ -> download = row.work },
        onFailure = { app.failure(it) },
        content = content,
    )
    download?.let { DownloadDialog(it) { download = null } }
}
