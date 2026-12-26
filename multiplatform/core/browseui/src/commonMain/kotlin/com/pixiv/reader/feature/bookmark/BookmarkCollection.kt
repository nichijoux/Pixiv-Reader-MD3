package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.BrowseCatalog
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.WorkBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 分类、公开范围与标签共同确定窗口。写入只回填原窗口，撤销还要校验账号与连接。 */
class BookmarkCollection<T : WorkEntry>(
    initial: BookmarkQuery,
    private val base: Query,
    private val catalog: BrowseCatalog<T>,
    private val relations: WorkRelations,
    private val accepts: ((T) -> Boolean)? = null,
) {
    private val version = relations::interactionVersion

    suspend fun tags(novel: Boolean, privateOnly: Boolean): List<String> {
        val current = relations.connectionCheck()
        val tags = catalog.bookmarkTags(novel, privateOnly)
        if (!current()) throw CancellationException("Session changed")
        return tags
    }

    private suspend fun save(row: T, enabled: Boolean, draft: BookmarkDraft) =
        relations.save(row.work, enabled, draft).getOrThrow()

    private val selected = MutableStateFlow(initial)
    val query = selected.asStateFlow()
    private val changes = MutableStateFlow(0)
    val revision = changes.asStateFlow()
    private val pages = mutableMapOf<BookmarkType, Pair<BookmarkQuery, PageController<T>>>()
    private val pending = mutableSetOf<String>()

    fun page(filter: BookmarkQuery): PageController<T> {
        val cached = pages[filter.type]
        if (cached != null && filter.type != query.value.type) return cached.second
        if (cached?.first == filter) return cached.second
        cached?.second?.invalidate()
        val page = PageController<T>(keyOf = { it.work.id }, accepts = accepts)
        pages[filter.type] = filter to page
        return page
    }

    fun select(next: BookmarkQuery) {
        if (next != query.value) selected.value = next
    }

    fun load(scope: CoroutineScope, filter: BookmarkQuery, more: Boolean = false, refresh: Boolean = false) {
        if (filter != query.value) return
        val page = page(filter)
        if (page.state.value.busy && !refresh || !more && !refresh && !page.needsInitialLoad()) return
        val request = filter.feed(base)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (more) page.more()
            else page.first(
                { catalog.fetch(request).window() }, { catalog.fetch(request, it).window() },
                preserve = refresh && page.state.value.hasPage, showRefreshError = true,
            )
        }
    }

    fun toggle(
        scope: CoroutineScope, row: T, enabled: Boolean,
        removed: (() -> Unit) -> Unit, failed: (Throwable) -> Unit,
    ) {
        val filter = query.value
        val item = row.work
        if (item.isNovel != filter.novel || !pending.add(item.blockKey)) return
        val origin = version()
        val page = page(filter)
        val restore = if (enabled) null else page.removeByKey(item.id)
        val draft = BookmarkDraft(filter.privateOnly, listOfNotNull(filter.tag))
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                save(row, enabled, draft)
                if (restore != null && origin == version()) {
                    removed {
                        if (origin == version()) scope.launch undo@{
                            if (origin != version()) return@undo
                            try {
                                save(row, true, draft)
                                if (origin == version()) restore()
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (error: Exception) {
                                if (origin == version()) failed(error)
                            }
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                restore?.invoke()
                throw cancel
            } catch (error: Exception) {
                restore?.invoke()
                if (origin == version()) failed(error)
            } finally {
                pending.remove(item.blockKey)
            }
        }
    }

    fun submit(
        scope: CoroutineScope, batch: WorkBatch, action: BatchOperation, ids: Set<Long>, draft: BookmarkDraft,
        download: (suspend (T) -> Unit)?,
        remaining: (Set<Long>) -> Unit, report: suspend (BatchResult<Long>) -> Unit,
    ) {
        val filter = query.value
        val page = page(filter)
        val items = page.state.value.items.associateBy { it.work.id }
        val targets = ids.intersect(items.keys)
        batch.start(
            targets, action, draft, known = { items.getValue(it).work.bookmarked },
            apply = { id, enabled, edit ->
                val item = items.getValue(id)
                if (enabled == null) requireNotNull(download).invoke(item)
                else save(item, enabled, edit)
            },
            onRemaining = { if (query.value === filter) remaining(it) },
        ) { result ->
            if (action != BatchOperation.DOWNLOAD && result.succeeded.isNotEmpty()) {
                changes.value++
                filter.reconcile(action, draft, result.succeeded) { page.removeByKey(it) }
                if (result.failed.isEmpty() && query.value === filter) load(scope, filter, refresh = true)
            }
            if (query.value === filter) report(result)
        }
    }
}
