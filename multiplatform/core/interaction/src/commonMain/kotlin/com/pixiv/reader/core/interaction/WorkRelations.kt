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

/** 列表、详情与编辑器共用同一组覆盖值。桌面按键通知 Compose，Android 在根宿主收集快照。 */
open class WorkRelations(
    private val version: () -> InteractionVersion,
    private val source: RelationSource,
    private val current: () -> Boolean = { true },
    private val limit: Int = Int.MAX_VALUE,
    private val changed: (String, BookmarkStatus?) -> Unit = { _, _ -> },
    followChanged: (Long, ToggleUiState) -> Unit = { _, _ -> },
) {
    private val overrides = MutableStateFlow<Map<String, BookmarkStatus>>(emptyMap())
    val marks = overrides.asStateFlow()
    val bookmarks = BookmarkWrites(version)
    val follows = ToggleWrites(version, followChanged)
    private val manga = ToggleWrites<Long>(version)
    private val novels = ToggleWrites<Long>(version)
    private val lookups = MutableStateFlow<Map<String, Any>>(emptyMap())

    fun watchlist(novel: Boolean) = if (novel) novels else manga

    val followStates = follows.states
    val mangaWatchlist = manga.states
    val novelWatchlist = novels.states
    fun watchUndo(seriesId: Long, novel: Boolean) = watchlist(novel).undoRemoval(seriesId)
    fun resetWatchUndo(novel: Boolean) = watchlist(novel).undo.clear()

    fun interactionVersion() = version()

    fun connectionCheck(): () -> Boolean {
        val expected = version()
        return { current() && version() == expected }
    }

    fun clear() {
        overrides.value = emptyMap()
        lookups.value = emptyMap()
        bookmarks.clear()
        follows.clear()
        novels.clear()
        manga.clear()
    }

    fun known(work: Work) = marks.value[work.blockKey]?.enabled

    fun initial(work: Work, enabled: Boolean) {
        val key = work.blockKey
        if (marks.value[key]?.busy != true) publish(key, BookmarkStatus(enabled, privateOnly = marks.value[key]?.privateOnly))
    }

    private fun publish(key: String, status: BookmarkStatus?) {
        val before = overrides.getAndUpdate { values ->
            if (status == null) return@getAndUpdate values - key
            val evict = if (values.size >= limit && key !in values) values.entries.firstOrNull { !it.value.busy }?.key else null
            (if (evict == null) values else values - evict) + (key to status)
        }
        if (before.size >= limit && key !in before) {
            before.keys.firstOrNull { it !in overrides.value }?.let { changed(it, null) }
        }
        changed(key, status)
    }

    suspend fun save(work: Work, enabled: Boolean, draft: BookmarkDraft, previous: Boolean = work.bookmarked): Result<Unit> {
        if (!current()) throw CancellationException("Session changed")
        val key = work.blockKey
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
