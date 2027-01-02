package com.pixiv.reader.core.interaction

import com.pixiv.reader.shared.BookmarkDetails
import com.pixiv.reader.shared.RelationSource
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import com.pixiv.reader.core.common.ToggleUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

data class BookmarkStatus(val enabled: Boolean?, val busy: Boolean = false, val privateOnly: Boolean? = null)

private const val MARK_GROUPS = 128

// 小集合和有序淘汰的桌面缓存沿用原有映射。Android 大会话只更新命中的分组，旧快照仍可读取。
private class BookmarkMarks private constructor(
    private val groups: Array<Map<String, BookmarkStatus>>,
    override val size: Int,
) : AbstractMap<String, BookmarkStatus>() {
    constructor(rows: Map<String, BookmarkStatus>) : this(Array(MARK_GROUPS) { emptyMap() }, rows.size) {
        for ((key, status) in rows) {
            val index = slot(key)
            groups[index] = groups[index] + (key to status)
        }
    }

    private fun slot(key: String) = key.hashCode() and groups.lastIndex
    override fun get(key: String) = groups[slot(key)][key]
    override fun containsKey(key: String) = get(key) != null
    override val entries: Set<Map.Entry<String, BookmarkStatus>> get() = groups.flatMapTo(LinkedHashSet(size)) { it.entries }

    fun updated(key: String, status: BookmarkStatus?): BookmarkMarks {
        val index = slot(key)
        val current = groups[index]
        val changed = current.withBookmark(key, status, Int.MAX_VALUE) { false }
        if (changed === current) return this
        val next = groups.copyOf()
        next[index] = changed
        return BookmarkMarks(next, size + changed.size - current.size)
    }

    override fun equals(other: Any?) = if (other is BookmarkMarks) {
        size == other.size && groups.contentEquals(other.groups)
    } else super.equals(other)

    override fun hashCode() = groups.sumOf { it.hashCode() }
}

fun Work.withRelations(mark: BookmarkStatus?, follow: ToggleUiState?): Work {
    val checked = if (isImage || isNovel) mark?.enabled ?: bookmarked else bookmarked
    val followed = follow?.isOn ?: creator.followed
    if (checked == bookmarked && followed == creator.followed) return this
    return copy(
        creator = if (followed == creator.followed) creator else creator.copy(followed = followed),
        bookmarked = checked,
    )
}

/** 列表、详情和编辑器共用覆盖值。UI 按键观察，点击时再读取当前账号的最新状态。 */
open class WorkRelations(
    private val version: () -> InteractionVersion,
    private val source: RelationSource,
    private val current: () -> Boolean = { true },
    private val limit: Int = Int.MAX_VALUE,
) {
    private val overrides = MutableStateFlow<Map<String, BookmarkStatus>>(emptyMap())
    val marks = overrides.asStateFlow()
    val bookmarks = BookmarkWrites(version)
    private val bookmarkUndos = UndoHistory<String>(version)
    val follows = ToggleWrites<Long>(version)
    private val manga = ToggleWrites<Long>(version)
    private val novels = ToggleWrites<Long>(version)
    private val lookups = MutableStateFlow<Map<String, Any>>(emptyMap())

    fun watchlist(novel: Boolean) = if (novel) novels else manga

    val followStates = follows.states
    fun watchStates(novel: Boolean) = watchlist(novel).states
    fun watchUndo(seriesId: Long, novel: Boolean) = watchlist(novel).undoRemoval(seriesId)
    fun resetWatchUndo(novel: Boolean) = watchlist(novel).undo.clear()

    fun bookmarkUndo(work: Work): () -> Boolean {
        val consume = bookmarkUndos.issue(work.blockKey)
        return { consume() && current() && !busy(work) && known(work) != true }
    }

    fun interactionVersion() = version()

    fun connectionCheck(): () -> Boolean {
        val expected = version()
        return { current() && version() == expected }
    }

    fun clear() {
        overrides.value = emptyMap()
        lookups.value = emptyMap()
        bookmarks.clear()
        bookmarkUndos.clear()
        follows.clear()
        novels.clear()
        manga.clear()
    }

    fun shown(work: Work) = work.withRelations(marks.value[work.blockKey], followStates.value[work.creator.id])
    fun known(work: Work) = marks.value[work.blockKey]?.enabled
    fun busy(work: Work) = marks.value[work.blockKey]?.busy == true

    fun launchBookmark(
        scope: CoroutineScope,
        work: Work,
        enabled: Boolean,
        draft: BookmarkDraft,
        failure: (Throwable) -> Unit,
        queued: Boolean = false,
    ) {
        if (queued || !busy(work)) launchWrite(scope, failure) {
            save(work, enabled, draft).getOrThrow()
        }
    }

    fun initial(work: Work, enabled: Boolean) {
        val key = work.blockKey
        if (marks.value[key]?.busy != true) publish(key, BookmarkStatus(enabled, privateOnly = marks.value[key]?.privateOnly))
    }

    private fun publish(key: String, status: BookmarkStatus?) {
        overrides.update { values ->
            if (values is BookmarkMarks) return@update values.updated(key, status)
            val next = values.withBookmark(key, status, limit) { !it.busy }
            if (limit == Int.MAX_VALUE && next.size > MARK_GROUPS) BookmarkMarks(next) else next
        }
    }

    suspend fun save(work: Work, enabled: Boolean, draft: BookmarkDraft, previous: Boolean = work.bookmarked): Result<Unit> {
        if (!current()) throw CancellationException("Session changed")
        val key = work.blockKey
        // 编辑标签或私密性后，旧通知不能再用原目录的参数写回。
        bookmarkUndos.invalidate(key)
        return bookmarks.submit(
            key, enabled, draft,
            current = { known(work) ?: previous },
            publish = { value, busy ->
                val privacy = when {
                    busy -> marks.value[key]?.privateOnly
                    !value -> null
                    else -> bookmarks.confirmed.value[key]?.privateOnly ?: marks.value[key]?.privateOnly
                }
                publish(key, BookmarkStatus(value, busy, privacy))
            },
            send = { source.bookmark(work, enabled, draft.privateOnly, draft.tags) },
        )
    }

    suspend fun follow(id: Long, enabled: Boolean, privateOnly: Boolean = false) =
        follows.change(id, enabled, privateOnly) { source.follow(id, enabled, privateOnly) }

    suspend fun watch(id: Long, novel: Boolean, enabled: Boolean) =
        watchlist(novel).change(id, enabled) { source.watch(id, novel, enabled) }

    fun launchWrite(scope: CoroutineScope, failure: (Throwable) -> Unit = {}, write: suspend () -> Unit) {
        val connected = connectionCheck()
        if (!connected()) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                write()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (connected()) failure(error)
            }
        }
    }

    fun editor(
        scope: CoroutineScope,
        work: () -> Work,
        defaultPrivate: () -> Boolean,
        tags: suspend (Boolean) -> List<String>,
        onLoadError: ((Throwable) -> Unit)? = null,
    ) = BookmarkSession(
        scope, version, bookmarks, { work().blockKey }, defaultPrivate,
        details = { source.bookmarkDetails(work()).let { BookmarkDraft(it.privateOnly, it.tags) } },
        tags = tags,
        submit = { draft, previous -> save(work(), true, draft, previous).getOrThrow() },
        onLoadError = onLoadError,
    )

    suspend fun bookmarkStored(
        work: Work,
        privateOnly: Boolean,
        signedIn: () -> Boolean,
    ): Result<Unit> {
        val key = work.blockKey
        if (known(work) != null) return Result.success(Unit)
        val token = Any()
        val active = lookups.getAndUpdate { if (key in it) it else it + (key to token) }
        if (key in active) return Result.success(Unit)
        var details: BookmarkDetails? = null
        val reading = BookmarkStatus(null, busy = true)
        publish(key, reading)
        return try {
            bookmarkUnknownIfAbsent(
                generation = { version().takeIf { signedIn() && lookups.value[key] === token } },
                isKnown = { known(work) != null },
                lookup = { source.bookmarkDetails(work).also { details = it }.bookmarked },
                markKnownBookmarked = { publish(key, BookmarkStatus(true, privateOnly = details?.privateOnly)) },
                addBookmark = { save(work, true, BookmarkDraft(privateOnly), previous = false).getOrThrow() },
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (marks.value[key] === reading) publish(key, null)
            lookups.update { if (it[key] === token) it - key else it }
        }
    }

    fun submitBatch(
        batch: WorkBatch,
        action: BatchOperation,
        ids: Set<Long>,
        draft: BookmarkDraft,
        target: (Long) -> Work,
        initial: (Long) -> Boolean?,
        onRemaining: (Set<Long>) -> Unit,
        download: (suspend (Work) -> Unit)? = null,
        onResult: suspend (BatchResult<Long>) -> Unit,
    ) {
        batch.start(
            ids, action, draft,
            known = { known(target(it)) ?: initial(it) },
            lookup = { source.bookmarkDetails(target(it)).bookmarked },
            apply = { id, enabled, edit ->
                val work = target(id)
                if (enabled == null) requireNotNull(download)(work)
                else save(work, enabled, edit, previous = action != BatchOperation.ADD).getOrThrow()
            },
            onRemaining = onRemaining, onResult = onResult,
        )
    }
}
