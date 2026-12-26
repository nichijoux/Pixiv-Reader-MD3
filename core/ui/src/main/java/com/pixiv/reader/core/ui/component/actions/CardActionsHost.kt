package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.common.R as CoreR
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.download.IllustBatchEnqueueResult
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.flow.StateFlow

class CardPayload(val illust: Illust?, val json: () -> String?)

interface CardActions {
    val readLaterIds: StateFlow<Set<String>>

    val quick: QuickBookmarks

    suspend fun setReadLater(target: CardSheetTarget<CardPayload>, enabled: Boolean): LocalResult?

    suspend fun setFilter(target: FilterTarget, enabled: Boolean): LocalResult?

    suspend fun quickDownloadIllust(illust: Illust): IllustBatchEnqueueResult
}

internal val LocalCardActionsHost = CardHost<CardPayload>()

@Composable
fun CardActionsHost(
    actions: CardActions,
    modifier: Modifier = Modifier,
    favoriteActions: FavoriteActions,
    content: @Composable () -> Unit,
) {
    val notificationHostState = rememberNotificationHostState()

    // 在宿主集中订阅，只在卡片按 ID 读值时建立重组依赖。
    val marks = favoriteActions.marks.collectAsStateWithLifecycle()
    val follows = favoriteActions.followStates.collectAsStateWithLifecycle()
    val resets by favoriteActions.sessionResets.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val blockedNotice = androidx.compose.ui.res.stringResource(R.string.card_msg_blocked_no_detail)
    val controller = remember(actions, resets, blockedNotice) {
        CardSession<CardPayload>(
            quick = actions.quick,
            marks = marks, follows = follows, scope = scope,
            onBlocked = { notificationHostState.show(blockedNotice, type = NotificationType.Info) },
            allowQueuedToggle = true, hero = true,
        )
    }

    val context = LocalContext.current
    val resources = LocalResources.current
    Box(modifier) {
        LocalCardActionsHost.Provide(
            cards = controller, notification = notificationHostState,
            readLaterIds = { actions.readLaterIds.collectAsStateWithLifecycle().value },
            changeLater = actions::setReadLater, changeFilter = actions::setFilter,
            copy = { label, text -> copyTextToClipboard(context, label, text) },
            share = { text ->
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(intent, null))
            },
            download = { target, perform ->
                target.payload.illust?.let { illust ->
                    perform {
                        val res = actions.quickDownloadIllust(illust)
                        val (resId, type) = when {
                            res.enqueued > 0 -> R.string.card_msg_download_enqueued to NotificationType.Success
                            res.skippedAlreadyDone > 0 -> R.string.card_msg_download_already_done to NotificationType.Info
                            else -> R.string.card_msg_download_busy to NotificationType.Info
                        }
                        notificationHostState.show(resources.getString(resId), type = type)
                    }
                }
            },
            onFailure = { error ->
                notificationHostState.show(
                    resources.getString(CoreR.string.core_msg_action_failed, error.message.orEmpty()), NotificationType.Error,
                )
            },
            onSaved = {
                notificationHostState.show(resources.getString(R.string.card_msg_bookmark_saved), NotificationType.Success)
            },
            onSaveFailure = { error ->
                notificationHostState.show(
                    resources.getString(R.string.card_msg_bookmark_failed, error.message.orEmpty()), NotificationType.Error,
                )
            },
            content = content,
        )
        NotificationHost(
            state = notificationHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = Spacing.lg),
        )
    }
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
