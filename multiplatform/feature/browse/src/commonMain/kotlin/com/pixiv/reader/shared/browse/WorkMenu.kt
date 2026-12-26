package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.CardSession
import com.pixiv.reader.core.ui.component.actions.QuickBookmarks
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import com.pixiv.reader.core.common.config.FeedFilter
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

internal val LocalCards = staticCompositionLocalOf<CardSession<Work>> { error("Missing desktop cards") }

@Composable
fun DesktopCardHost(page: Any, content: @Composable () -> Unit) {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val prefs = app.library.preferences.collectAsState()
    val marks = app.relations.marks.collectAsState()
    val follows = app.relations.followStates.collectAsState()
    val scope = rememberCoroutineScope()
    val cards = remember(app, page, account.connectionVersion) {
        lateinit var quick: QuickBookmarks
        quick = QuickBookmarks(scope, app.relations, { prefs.value.privateFavorites }, app.catalog::bookmarkTags) {
            app.failure(it)
            quick.close()
        }
        CardSession<Work>(
            quick, rules = {
                val rules = prefs.value
                CardBlockRules(rules.blockedWorks, rules.blockedUsers.toSet(), FeedFilter.normalizedTags(rules.mutedTags.asSequence()))
            },
            mark = { marks.value[it] }, followed = { follows.value[it] },
            toggle = { work, value -> app.bookmark(work, value, prefs.value.privateFavorites) },
            follow = { id, value -> app.follow(Creator(id, "", followed = !value)) },
            onBlocked = { app.message(Res.string.card_msg_blocked_no_detail) },
            signedIn = { app.accounts.state.value.active != null },
            canFollow = { it != app.accounts.state.value.active?.uid },
        )
    }
    DisposableEffect(cards) { onDispose { cards.quick.close() } }
    CompositionLocalProvider(LocalCards provides cards, content = content)
    key(cards) { CardOverlays(cards) }
}

@Composable
private fun CardOverlays(cards: CardSession<Work>) {
    val app = LocalApp.current
    var download by remember { mutableStateOf<Work?>(null) }
    cards.quick.Sheet(onFailure = { app.failure(it) })
    download?.let { DownloadDialog(it) { download = null } }
    if (cards.menu.selected == null) return
    cards.menu.Sheet(
        rules = cards.blockRules, signedIn = cards.signedIn(), lookupLater = app.library::isLater,
        notification = LocalNotificationHostState.current, copiedType = NotificationType.Success,
        perform = { app.runTask(block = it) }, changeLater = { row, enabled -> app.changeLater(row.payload, enabled) },
        changeFilter = app.localActions::filter,
        copy = { _, text -> app.actions.copy(text) },
        share = { text ->
            app.actions.copy(text)
            app.message(Res.string.desktop_share_ready)
        },
        download = { download = it.work },
        edit = cards.quick::open,
    )
}
