package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.interaction.CommentSession
import com.pixiv.reader.core.comment.ui.CommentScreen
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.interaction.CommentSlice
import androidx.compose.runtime.*
import com.pixiv.reader.core.comment.ui.DesktopCommentFields
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CommentPane(work: Work, inline: Boolean, onClose: () -> Unit) = key(work.key, LocalApp.current.translations) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val session by app.accounts.state.collectAsState()
    val uid = session.active?.uid ?: 0
    val readOnly = (!work.isImage && !work.isNovel) || uid <= 0L
    val scope = rememberCoroutineScope()
    val translator = app.translations
    val comments = remember(app, translator) {
        CommentSession<Comment, Sticker>(scope, DesktopCommentFields, app.commentDrafts, app::interactionVersion, translator) {
            app.message(Res.string.comment_translate_failed, MessageType.ERROR)
        }
    }
    LaunchedEffect(comments, uid, prefs.blockedUsers, prefs.spamFilter, prefs.commentFilterRules) {
        comments.thread.filter(uid, prefs.blockedUsers, prefs.spamFilter, prefs.commentFilterRules)
    }
    LaunchedEffect(comments, readOnly, session.connectionVersion) {
        comments.select(work.key, if (readOnly) null else app.catalog::stickers) { cursor, parent ->
            val result = app.catalog.comments(work, cursor, parent)
            CommentSlice(result.items, result.cursor)
        }
    }
    DesktopCommentFields.CommentScreen(
        session = comments, ownUid = uid, inline = inline, readOnly = readOnly,
        errorLabel = stringResource(Res.string.core_comment_failed), onBack = onClose,
        onOpenUser = { id -> if (id > 0) app.navigate(Destination.Detail(Work(id, Kind.USER, "", Creator(id, "")))) },
        submit = { parent, stamp, published -> app.postComment(work, parent ?: 0L, stamp, published) },
        onDelete = { id ->
            comments.delete(id, uid, readOnly, send = { app.catalog.deleteComment(id, work.isNovel) },
                failed = { app.failure(it, Res.string.core_comment_delete_failed) },
            ) { app.message(Res.string.core_comment_deleted) }
        },
    )
}
