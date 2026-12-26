package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.LibraryActions
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.shared.MutedHistory
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MuteState(
    val history: MutedHistory = MutedHistory(),
    val loading: Boolean = true,
    val failed: Boolean = false,
)

// 服务端静音记录只读。重试只替换仍属于当前连接的结果，不影响设备上的过滤规则。
class BlockedSession(
    private val scope: CoroutineScope,
    private val edits: LibraryEdits,
    private val actions: LibraryActions,
    private val save: suspend (SettingsChange) -> Unit,
    private val connected: () -> () -> Boolean,
    private val fetch: suspend () -> MutedHistory,
) {
    private val mutable = MutableStateFlow(MuteState())
    val server = mutable.asStateFlow()
    private var request: Job? = null

    init {
        load()
    }

    fun load() {
        request?.cancel()
        actions.refreshFilters()
        val current = connected()
        mutable.value = mutable.value.copy(loading = true, failed = false)
        request = scope.launch {
            try {
                val history = fetch()
                ensureActive()
                if (current()) mutable.value = MuteState(history, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                if (current()) mutable.value = mutable.value.copy(failed = true)
            } finally {
                if (isActive) mutable.value = mutable.value.copy(loading = false)
            }
        }
    }

    fun spam(enabled: Boolean) = edits.launch { save(SettingsChange(filterSpamComments = enabled)) }
    fun add(target: FilterTarget) = edits.launch { actions.filter(target, true) }

    fun remove(target: FilterTarget) {
        val message = when (target) {
            FilterTarget.AllTags -> Res.string.blocked_tags_cleared_msg
            is FilterTarget.Author -> Res.string.user_local_unblocked
            is FilterTarget.Work -> Res.string.blocked_work_unblocked_msg
            is FilterTarget.Tag -> Res.string.blocked_tag_removed_msg
            is FilterTarget.Comment -> Res.string.blocked_rule_removed_msg
        }
        edits.remove(message, { count ->
            when (target) {
                FilterTarget.AllTags -> listOf(count)
                is FilterTarget.Tag -> listOf(target.label)
                is FilterTarget.Comment -> listOf(target.rule)
                else -> emptyList()
            }
        }) { actions.filter(target, false) }
    }
}
