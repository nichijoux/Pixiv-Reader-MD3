package com.pixiv.reader.shared.library

import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.ui.BlockedLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun BlockedSettings(saved: Preferences) {
    val app = LocalApp.current
    val notices = LocalNotificationHostState.current
    val undo = stringResource(Res.string.action_undo)
    var history by remember { mutableStateOf(MutedHistory()) }
    var loading by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(retry, app.catalog) {
        loading = true
        failed = false
        try {
            history = app.catalog.mutedHistory()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
    fun change(update: (Preferences) -> Preferences) {
        app.runTask { app.changePreferences(update) }
    }
    fun remove(
        message: suspend () -> String,
        update: (Preferences) -> Preferences,
        restore: (Preferences) -> Preferences,
    ) {
        app.runTask {
            app.changePreferences(update)
            notices?.show(message(), NotificationType.Info, undo) { change(restore) }
        }
    }
    fun open(id: Long, kind: Kind) {
        app.navigate(Destination.Detail(Work(id, kind, "", Creator(if (kind == Kind.USER) id else 0, ""))))
    }
    BlockedLayout(
        mutedUsers = history.users,
        mutedTags = history.tags,
        localTags = saved.mutedTags,
        localBlockedWorks = saved.blockedWorks,
        localBlockedUsers = saved.blockedUsers.associateWith { saved.blockedNames[it].orEmpty() },
        filterSpamComments = saved.spamFilter,
        commentFilterRules = saved.commentFilterRules,
        isLoading = loading, serverError = failed,
        onBack = app.back,
        onOpenUser = { open(it, Kind.USER) },
        onOpenIllust = { open(it, Kind.ILLUST) },
        onOpenNovel = { open(it, Kind.NOVEL) },
        onAddTag = { tag -> change { it.copy(mutedTags = it.mutedTags + tag) } },
        onRemoveTag = { tag ->
            remove({ getString(Res.string.blocked_tag_removed_msg, tag) },
                { it.copy(mutedTags = it.mutedTags - tag) }, { it.copy(mutedTags = it.mutedTags + tag) })
        },
        onClearTags = {
            val tags = saved.mutedTags
            remove({ getString(Res.string.blocked_tags_cleared_msg, tags.size) },
                { it.copy(mutedTags = it.mutedTags - tags.toSet()) }, { it.copy(mutedTags = tags + it.mutedTags) })
        },
        onRemoveWork = { key ->
            remove({ getString(Res.string.blocked_work_unblocked_msg) },
                { it.copy(blockedWorks = it.blockedWorks - key) }, { it.copy(blockedWorks = it.blockedWorks + key) })
        },
        onRemoveUser = { id ->
            val name = saved.blockedNames[id].orEmpty()
            remove({ getString(Res.string.user_local_unblocked) },
                { it.withUserBlock(id, name, false) }, { it.withUserBlock(id, name, true) })
        },
        onSetSpamFilter = { enabled -> change { it.copy(spamFilter = enabled) } },
        onAddRule = { rule -> change { it.copy(commentFilterRules = it.commentFilterRules + rule) } },
        onRemoveRule = { rule ->
            remove({ getString(Res.string.blocked_rule_removed_msg, rule) },
                { it.copy(commentFilterRules = it.commentFilterRules - rule) },
                { it.copy(commentFilterRules = it.commentFilterRules + rule) })
        },
        onRetry = { retry++ },
    )
}
