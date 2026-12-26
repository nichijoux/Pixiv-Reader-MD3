package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalResult
import kotlinx.coroutines.CancellationException
import com.pixiv.reader.core.common.R as CoreR
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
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
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class CardPayload(val illust: Illust?, val json: () -> String?)

interface CardActions {
    val readLaterIds: StateFlow<Set<String>>

    val blockedIds: StateFlow<Set<String>>

    val blockedUserIds: StateFlow<Set<Long>>

    val mutedTags: StateFlow<Set<String>>

    val quick: QuickBookmarks

    suspend fun setReadLater(target: CardSheetTarget<CardPayload>, enabled: Boolean): LocalResult?

    suspend fun setFilter(target: FilterTarget, enabled: Boolean): LocalResult?

    suspend fun quickDownloadIllust(illust: Illust): IllustBatchEnqueueResult
}

internal val LocalCardActionsHost = staticCompositionLocalOf<CardSession<CardPayload>?> { null }

@Composable
fun CardActionsHost(
    actions: CardActions,
    modifier: Modifier = Modifier,
    favoriteActions: FavoriteActions,
    content: @Composable () -> Unit,
) {
    val notificationHostState = rememberNotificationHostState()

    // 在宿主集中订阅，只在卡片按 ID 读值时建立重组依赖。
    val blocked = actions.blockedIds.collectAsStateWithLifecycle()
    val users = actions.blockedUserIds.collectAsStateWithLifecycle()
    val muted = actions.mutedTags.collectAsStateWithLifecycle()
    val marks = favoriteActions.marks.collectAsStateWithLifecycle()
    val follows = favoriteActions.followStates.collectAsStateWithLifecycle()
    val resets by favoriteActions.sessionResets.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val blockedNotice = androidx.compose.ui.res.stringResource(R.string.card_msg_blocked_no_detail)
    val controller = remember(actions, resets, blockedNotice) {
        CardSession<CardPayload>(
            quick = actions.quick, rules = { CardBlockRules(blocked.value, users.value, muted.value) },
            mark = { marks.value[it] }, followed = { follows.value[it] },
            toggle = { work, checked ->
                favoriteActions.launchWrite(scope) {
                    favoriteActions.save(work, checked, BookmarkDraft(favoriteActions.defaultPrivate))
                }
            },
            follow = { id, followed -> favoriteActions.toggleFollowUserSilent(scope, id, followed) },
            onBlocked = { notificationHostState.show(blockedNotice, type = NotificationType.Info) },
            allowQueuedToggle = true, hero = true,
        )
    }

    CompositionLocalProvider(LocalCardActionsHost provides controller) {
        Box(modifier = modifier) {
            content()
            CardActionSheetOverlay(actions, controller, notificationHostState)
            val resources = LocalResources.current
            actions.quick.Sheet(
                onSaved = {
                    notificationHostState.show(resources.getString(R.string.card_msg_bookmark_saved), type = NotificationType.Success)
                },
                onFailure = { error ->
                    notificationHostState.show(
                        resources.getString(R.string.card_msg_bookmark_failed, error.message.orEmpty()), type = NotificationType.Error,
                    )
                },
            )
            NotificationHost(
                state = notificationHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = Spacing.lg),
            )
        }
    }
}

@Composable
private fun CardActionSheetOverlay(
    actions: CardActions,
    controller: CardSession<CardPayload>,
    notificationHostState: NotificationHostState,
) {
    // 收起菜单不应取消已经确认的入队、持久化或通知操作。
    val scope = rememberCoroutineScope()
    if (controller.menu.selected == null) return
    val context = LocalContext.current
    val resources = LocalResources.current
    val readLaterIds by actions.readLaterIds.collectAsStateWithLifecycle()
    val rules = controller.blockRules
    fun perform(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                notificationHostState.show(
                    text = resources.getString(CoreR.string.core_msg_action_failed, failure.message.orEmpty()),
                    type = NotificationType.Error,
                )
            }
        }
    }

    controller.menu.Sheet(
        rules = rules, readLaterIds = readLaterIds, notification = notificationHostState, perform = ::perform,
        changeLater = actions::setReadLater, changeFilter = actions::setFilter,
        copy = { label, text -> copyTextToClipboard(context, label, text) },
        share = { text ->
            val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(intent, null))
        },
        download = { target ->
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
        edit = actions.quick::open,
    )
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
