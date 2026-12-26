package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.datastore.commentFilters
import com.pixiv.reader.core.interaction.CommentSession
import com.pixiv.reader.core.comment.ui.CommentScreen
import com.pixiv.reader.core.common.MessageType
import androidx.compose.runtime.*
import com.pixiv.reader.core.comment.ui.DesktopCommentFields
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CommentPane(work: Work, inline: Boolean, onClose: () -> Unit) = key(work.key, LocalApp.current.translations) {
    val app = LocalApp.current
    val device = LocalDeviceSettings.current
    val session by app.accounts.state.collectAsState()
    val uid = session.active?.uid ?: 0
    val readOnly = (!work.isImage && !work.isNovel) || uid <= 0L
    val scope = rememberCoroutineScope()
    val translator = app.translations
    val comments = remember(app, translator) {
        CommentSession<Comment, Sticker>(scope, DesktopCommentFields, app.comments, translator) {
            app.message(Res.string.comment_translate_failed, MessageType.ERROR)
        }
    }
    val filters = remember(device) { device.local.commentFilters(device.values.spamFilter) }
    LaunchedEffect(comments, uid, filters) {
        comments.thread.filter(uid, filters.blocked, filters.spam, filters.rules)
    }
    LaunchedEffect(comments, readOnly, session.connectionVersion) {
        comments.select(work, readOnly)
    }
    DesktopCommentFields.CommentScreen(
        session = comments, ownUid = uid, inline = inline, readOnly = readOnly,
        errorLabel = stringResource(Res.string.core_comment_failed), onBack = onClose,
        onOpenUser = app::openUser,
    )
}
