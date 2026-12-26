package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.pixiv.reader.core.ui.component.actions.CardActionSheet
import com.pixiv.reader.core.ui.component.actions.CardSheetTarget
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

private class SheetTarget(work: Work) : CardSheetTarget {
    override val targetType = if (work.isNovel) "novel" else "illust"
    override val targetId = work.id
    override val title = work.title
    override val coverUrl = work.cardCover ?: work.cover
    override val authorId = work.creator.id
    override val authorName = work.creator.name
    override val tags = work.cardTags ?: work.tags
}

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

internal class WorkMenu(val localOnly: Boolean = false, val stored: Boolean = false) {
    var actions by mutableStateOf<Work?>(null)
    var bookmark by mutableStateOf<Work?>(null)
    var download by mutableStateOf<Work?>(null)
}

@Composable
internal fun WorkMenuHost(menu: WorkMenu) {
    menu.actions?.let { seed -> key(seed.key) { WorkSheet(menu, seed) } }
    menu.bookmark?.let { BookmarkDialog(it) { menu.bookmark = null } }
    menu.download?.let { DownloadDialog(it) { menu.download = null } }
}

@Composable
private fun WorkSheet(menu: WorkMenu, seed: Work) {
    val app = LocalApp.current
    val work = app.shown(seed)
    val actions = app.menuActions(work, menu.localOnly) ?: return
    val target = remember(work) { SheetTarget(work) }
    val prefs by app.library.preferences.collectAsState()
    val rules = remember(prefs.blockedWorks, prefs.blockedUsers, prefs.mutedTags) {
        CardBlockRules(prefs.blockedWorks, prefs.blockedUsers.toSet(), FeedFilter.normalizedTags(prefs.mutedTags.asSequence()))
    }
    CardActionSheet(
        target = target, work = actions, rules = rules, bookmarkKnown = !menu.stored || app.knownBookmark(work),
        readLater = null, lookupLater = { app.library.isLater(work) },
        notification = LocalNotificationHostState.current, copiedType = NotificationType.Success,
        perform = { app.runTask(block = it) }, changeLater = { app.changeLater(work, it) },
        changeFilter = app.localActions::filter,
        copy = { _, text -> app.actions.copy(text) },
        share = { text ->
            app.actions.copy(text)
            app.message(Res.string.desktop_share_ready)
        },
        onDownloadIllust = { menu.download = work },
        onEditBookmark = { menu.bookmark = work },
        onDismiss = { if (menu.actions === seed) menu.actions = null },
    )
}
