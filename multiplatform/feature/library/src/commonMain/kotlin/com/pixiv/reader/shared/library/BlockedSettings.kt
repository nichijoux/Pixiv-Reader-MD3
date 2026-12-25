package com.pixiv.reader.shared.library

import com.pixiv.reader.core.interaction.FilterTarget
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
    val session by app.accounts.state.collectAsState()
    LaunchedEffect(retry, app.catalog, session.connectionVersion) {
        app.localActions.refreshFilters()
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
    fun remove(target: FilterTarget, message: suspend (Int) -> String) {
        app.runTask {
            val result = app.localActions.filter(target, false) ?: return@runTask
            notices?.show(message(result.count), NotificationType.Info, undo) { app.runTask { result.undo() } }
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
        onAddTag = { tag -> app.runTask { app.localActions.filter(FilterTarget.Tag(tag), true) } },
        onRemoveTag = { tag ->
            remove(FilterTarget.Tag(tag)) { getString(Res.string.blocked_tag_removed_msg, tag) }
        },
        onClearTags = {
            remove(FilterTarget.AllTags) { count -> getString(Res.string.blocked_tags_cleared_msg, count) }
        },
        onRemoveWork = { key ->
            remove(FilterTarget.Work(key)) { getString(Res.string.blocked_work_unblocked_msg) }
        },
        onRemoveUser = { id ->
            remove(FilterTarget.Author(id)) { getString(Res.string.user_local_unblocked) }
        },
        onSetSpamFilter = { enabled -> app.runTask { app.changePreferences { it.copy(spamFilter = enabled) } } },
        onAddRule = { rule -> app.runTask { app.localActions.filter(FilterTarget.Comment(rule), true) } },
        onRemoveRule = { rule ->
            remove(FilterTarget.Comment(rule)) { getString(Res.string.blocked_rule_removed_msg, rule) }
        },
        onRetry = { retry++ },
    )
}
