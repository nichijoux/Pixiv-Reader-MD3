package com.pixiv.reader.core.interaction

import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.common.config.LocalFilters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 本地写入由宿主在一次 DataStore 编辑或 SQLite 事务中完成。只有已落库的操作能产生撤销。 */
class LocalActions(
    private val version: () -> InteractionVersion,
    private val edit: suspend ((LocalFilters) -> LocalFilters) -> Unit,
) : LibraryActions {
    private val lock = Mutex()
    private val history = UndoHistory<Any>(version)

    override fun refreshFilters() = history.invalidateWhere { it is String && it.startsWith("filter:") }

    suspend fun changeLater(
        work: Work,
        apply: suspend () -> (suspend () -> Unit)?,
    ): LocalResult? {
        if (work.id <= 0 || !work.isImage && !work.isNovel) return null
        return change("later:${work.blockKey}") { apply()?.let { LocalResult(undo = it) } }
    }

    suspend fun clearStored(type: String, later: Boolean, apply: suspend () -> LocalResult?): LocalResult? =
        change("clear:$later:$type") {
            if (later) history.invalidateWhere { it is String && it.startsWith("later:$type:") }
            apply()
        }

    override suspend fun <T> restoreBackup(restore: suspend () -> T): T = withOwner {
        restore().also { history.clear() }
    }

    private suspend fun <T> withOwner(action: suspend (InteractionVersion) -> T): T {
        val source = version()
        return lock.withLock {
            currentCoroutineContext().ensureActive()
            if (source != version()) throw CancellationException("Local owner changed")
            checkResultOwner({ source == version() }) { action(source) }
        }
    }

    suspend fun change(key: Any, apply: suspend () -> LocalResult?): LocalResult? = withOwner { source ->
        val current = history.issue(key)
        val result = apply() ?: return@withOwner null
        LocalResult(result.count) {
            lock.withLock {
                if (current()) checkResultOwner({ source == version() }) { result.undo() }
            }
        }
    }

    override suspend fun filter(target: FilterTarget, enabled: Boolean): LocalResult? = change("filter:${target.key}") {
        var result: LocalResult? = null
        val source = version()
        edit { before ->
            if (source != version()) return@edit before
            val after = before.withFilter(target, enabled)
            if (after != before) {
                if (target == FilterTarget.AllTags) history.invalidateWhere { it is String && it.startsWith("filter:tag:") }
                val count = if (target == FilterTarget.AllTags) before.tags.size else 1
                result = LocalResult(count) {
                    edit { latest ->
                        if (source != version()) latest else latest.restore(target, before, after, enabled)
                    }
                }
            }
            after
        }
        result
    }
}

private fun String.singleLine() = trim().replace('\n', ' ').replace('\r', ' ')

private fun LocalFilters.withFilter(target: FilterTarget, enabled: Boolean): LocalFilters = when (target) {
    is FilterTarget.Work -> copy(works = if (enabled) works + target.work else works - target.work)
    is FilterTarget.Author -> withUserBlock(target.id, target.name.orEmpty(), enabled)
    is FilterTarget.Tag -> {
        val label = target.label.singleLine()
        val matches = { tag: String -> tag.trim().lowercase() == label.lowercase() }
        when {
            label.isBlank() -> this
            !enabled -> copy(tags = tags.filterNot(matches))
            tags.any(matches) -> this
            else -> copy(tags = tags + label)
        }
    }
    is FilterTarget.Comment -> {
        val value = target.rule.singleLine()
        when {
            value.isBlank() -> this
            !enabled -> copy(commentRules = commentRules.filterNot { it == value })
            value in commentRules -> this
            else -> copy(commentRules = commentRules + value)
        }
    }
    FilterTarget.AllTags -> copy(tags = emptyList())
}

private fun LocalFilters.restore(
    target: FilterTarget,
    before: LocalFilters,
    after: LocalFilters,
    enabled: Boolean,
): LocalFilters = when (target) {
    is FilterTarget.Author -> if (users[target.id] != after.users[target.id]) this
        else withFilter(FilterTarget.Author(target.id, before.users[target.id]), !enabled)
    is FilterTarget.Work -> if ((target.work in works) != enabled) this else withFilter(target, !enabled)
    is FilterTarget.Tag, FilterTarget.AllTags -> {
        val removed = before.tags - after.tags.toSet()
        val added = after.tags - before.tags.toSet()
        val keep = tags - added.toSet()
        val names = keep.mapTo(mutableSetOf()) { it.trim().lowercase() }
        copy(tags = removed.filter { it.trim().lowercase() !in names } + keep)
    }
    is FilterTarget.Comment -> withFilter(target, !enabled)
}
