package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import com.pixiv.reader.core.ui.component.actions.CardActionSheet
import com.pixiv.reader.core.ui.component.actions.CardSheetTarget
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

private class SheetTarget(work: Work) : CardSheetTarget {
    override val targetType = if (work.isNovel) "novel" else "illust"
    override val targetId = work.id
    override val title = work.title
    override val coverUrl = work.cardCover ?: work.cover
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
    val notification = LocalNotificationHostState.current
    val undoText = stringResource(Res.string.action_undo)
    val owner = work.creator.id
    val blocked = work.blockKey in prefs.blockedWorks
    val blockedOwner = owner in prefs.blockedUsers
    val muted = remember(prefs.mutedTags) { prefs.mutedTags.mapTo(mutableSetOf()) { it.lowercase() } }
    var later by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(work.key) {
        try {
            later = app.library.isLater(work)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // 不阻断菜单其余操作；点按时重新查询后再更新。
        }
    }
    val idCopied = stringResource(Res.string.card_msg_id_copied, work.id)
    val workMessage = stringResource(if (blocked) Res.string.card_msg_unblocked else Res.string.card_msg_blocked)
    val ownerMessage = stringResource(if (blockedOwner) Res.string.card_msg_author_unblocked else Res.string.card_msg_author_blocked)
    val added = stringResource(Res.string.card_msg_read_later_added)
    val removed = stringResource(Res.string.card_msg_read_later_removed)

    fun acknowledge(text: String, result: LocalResult?) {
        if (result == null) return
        notification?.show(text, NotificationType.Success, undoText) { app.runTask { result.undo() } }
    }

    CardActionSheet(
        target = target,
        inReadLater = later == true,
        isBlocked = blocked,
        isAuthorBlocked = blockedOwner,
        mutedTags = muted,
        canEditBookmark = actions.canBookmark && (!menu.stored || app.knownBookmark(work)),
        onDownloadIllust = if (actions.canDownload) ({ menu.download = work }) else null,
        onEditBookmark = { menu.bookmark = work },
        onCopyId = {
            app.runTask {
                app.actions.copy(work.id.toString())
                notification?.show(idCopied)
            }
        },
        onCopyLink = { app.runTask { app.actions.copy(actions.url); app.message(Res.string.card_msg_link_copied) } },
        onShareLink = {
            app.runTask {
                app.actions.copy(actions.share(work.title))
                app.message(Res.string.desktop_share_ready)
            }
        },
        onToggleReadLater = {
            app.runTask {
                val wasLater = later ?: app.library.isLater(work)
                acknowledge(if (wasLater) removed else added, app.changeLater(work, !wasLater))
            }
        },
        onToggleBlock = {
            app.runTask {
                acknowledge(workMessage, app.localActions.filter(FilterTarget.Work(work.blockKey), !blocked))
            }
        },
        onToggleBlockAuthor = if (owner <= 0) null else ({
            app.runTask {
                val author = FilterTarget.Author(owner, work.creator.name)
                acknowledge(ownerMessage, app.localActions.filter(author, !blockedOwner))
            }
        }),
        onToggleMutedTag = { tag ->
            val wasMuted = tag.trim().lowercase() in muted
            val text = if (wasMuted) Res.string.card_msg_tag_unmuted else Res.string.card_msg_tag_muted
            app.runTask {
                val message = org.jetbrains.compose.resources.getString(text, tag)
                acknowledge(message, app.localActions.filter(FilterTarget.Tag(tag), !wasMuted))
            }
        },
        onDismiss = { if (menu.actions === seed) menu.actions = null },
    )
}
