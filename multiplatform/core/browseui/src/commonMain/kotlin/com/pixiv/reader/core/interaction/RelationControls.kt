package com.pixiv.reader.core.interaction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.design.AppNotice
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.StringResource

/** 请求提交到宿主的账号作用域。只有发起操作的页面仍在显示该目标时，才反馈成功或失败。 */
class RelationControls(
    val scope: CoroutineScope,
    val relations: WorkRelations,
    private val ownId: () -> Long? = { null },
    private val showSuccess: Boolean = true,
    private val failure: (Throwable) -> Unit,
    private val notify: (AppNotice) -> Unit,
) {
    fun submit(
        current: () -> Boolean = { true },
        failed: (Throwable) -> Unit = failure,
        action: suspend () -> Unit,
    ) {
        if (current()) relations.launchWrite(scope, { if (current()) failed(it) }, action)
    }

    fun success(label: StringResource, always: Boolean = false) {
        if (showSuccess || always) notify(AppNotice(label, MessageType.SUCCESS))
    }

    fun error(label: StringResource) = notify(AppNotice(label, MessageType.ERROR))

    @Composable
    fun followState(author: Creator): ToggleUiState {
        val states by relations.followStates.collectAsState()
        return states[author.id] ?: ToggleUiState.from(author.followed)
    }

    fun canFollow(author: Creator) = author.id > 0 && author.id != ownId() &&
        relations.followStates.value[author.id]?.inFlight != true

    fun follow(
        author: Creator, privateOnly: Boolean = false, profile: Boolean = false, current: () -> Boolean = { true },
    ) {
        if (!canFollow(author)) return
        val enabled = !(relations.followStates.value[author.id]?.isOn ?: author.followed)
        if (privateOnly && !enabled) return
        submit(current) {
            relations.follow(author.id, enabled, privateOnly).getOrThrow()
            if (current()) success(when {
                !enabled -> Res.string.core_msg_unfollowed
                privateOnly -> Res.string.core_msg_followed_private
                profile -> Res.string.core_msg_followed
                else -> Res.string.core_msg_followed_author
            })
        }
    }

    fun bookmark(work: Work, enabled: Boolean, privateOnly: Boolean, current: () -> Boolean = { true }) {
        val mark = relations.marks.value[work.blockKey]
        if (work.id <= 0L || mark?.busy == true || mark?.enabled == enabled) return
        submit(current) {
            relations.save(work, enabled, BookmarkDraft(privateOnly)).getOrThrow()
            if (work.isNovel && current()) success(
                if (enabled) Res.string.core_msg_bookmarked else Res.string.core_msg_unbookmarked,
            )
        }
    }

    @Composable
    fun reading(
        work: Work?,
        initialWatch: Boolean?,
        defaultPrivate: () -> Boolean,
        current: () -> Boolean,
        requireWatchLookup: Boolean = false,
    ): ReadingActions {
        val marks by relations.marks.collectAsState()
        val mark = work?.let { marks[it.blockKey] }
        val bookmarked = mark?.enabled ?: (work?.bookmarked == true)
        val series = work?.seriesId?.takeIf { it > 0 }
        val watch = watchState(series, novel = true, initial = initialWatch == true)
        val available = series != null && (!requireWatchLookup || initialWatch != null && !watch.inFlight)
        return ReadingActions(
            bookmarked, watch.isOn.takeIf { available },
            bookmark = { if (work != null) bookmark(work, !bookmarked, defaultPrivate(), current) },
            watch = { if (available && series != null) watch(series, true, !watch.isOn, current) },
        )
    }

    @Composable
    fun watchState(id: Long?, novel: Boolean, initial: Boolean = false): ToggleUiState {
        val states by key(novel) { relations.watchlist(novel).states.collectAsState() }
        return states[id] ?: ToggleUiState.from(initial)
    }

    fun watch(
        id: Long, novel: Boolean, enabled: Boolean, current: () -> Boolean = { true },
        alwaysNotify: Boolean = false, onSuccess: () -> Unit = {},
    ) {
        val state = relations.watchlist(novel).states.value[id]
        if (id <= 0 || state?.inFlight == true || state?.isOn == enabled) return
        submit(current) {
            relations.watch(id, novel, enabled).getOrThrow()
            if (current()) {
                success(if (enabled) Res.string.core_msg_watching_added else Res.string.core_msg_watching_removed, alwaysNotify)
                onSuccess()
            }
        }
    }

    fun removeWatch(series: Work) {
        val id = series.id
        val novel = series.novelSeries
        val state = relations.watchlist(novel).states.value[id]
        if (id <= 0 || series.muted || state != null && state != ToggleUiState.ON) return
        submit {
            relations.watch(id, novel, false).getOrThrow()
            val valid = relations.watchUndo(id, novel)
            notify(AppNotice(Res.string.core_msg_watching_removed, MessageType.INFO, actionRes = Res.string.action_undo) {
                if (valid()) submit { relations.watch(id, novel, true).getOrThrow() }
            })
        }
    }
}

class ReadingActions(
    val bookmarked: Boolean,
    val watching: Boolean?,
    val bookmark: () -> Unit,
    val watch: () -> Unit,
)
