package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.BrowseCatalog
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.download.selectedWorks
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
    private val emptyPreview = PageController<T>().apply { invalidate() }
    private val pending = mutableSetOf<String>()

    fun page(filter: BookmarkQuery): PageController<T> {
        val cached = pages[filter.type]
        if (cached?.first == filter) return cached.second
        // 预组合不能显示另一公开范围或标签的旧内容，也不能提前丢弃切回时可复用的游标。
        if (filter != query.value) return emptyPreview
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
        // 详情编辑可能先于列表刷新。移除会清空已确认的标签，撤销前需保留它们和已知的私密性。
        val saved = if (restore == null) null else relations.bookmarks.confirmed.value[item.blockKey]
        val draft = BookmarkDraft(
            privateOnly = filter.privateOnly || saved?.privateOnly == true ||
                restore != null && relations.marks.value[item.blockKey]?.privateOnly == true,
            tags = saved?.tags ?: listOfNotNull(filter.tag),
        )
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                save(row, enabled, draft)
                if (restore != null && origin == version()) {
                    val consume = relations.bookmarkUndo(item)
                    removed {
                        scope.launch undo@{
                            if (!consume()) return@undo
                            try {
                                save(row, true, draft)
                                if (origin == version() && !filter.removesFromPage(BatchOperation.EDIT, draft)) restore()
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
        val items = selectedWorks(page.state.value.items, ids) { it.work.id }
        val targets = ids.intersect(items.keys)
        var completed = false
        fun reconcile(succeeded: Set<Long>) {
            if (action == BatchOperation.DOWNLOAD || succeeded.isEmpty()) return
            changes.value++
            if (filter.removesFromPage(action, draft)) page.removeByKeys(succeeded)
        }
        batch.start(
            targets, action, draft, known = { items.getValue(it).work.bookmarked },
            apply = { id, enabled, edit ->
                val item = items.getValue(id)
                if (enabled == null) requireNotNull(download).invoke(item)
                else save(item, enabled, edit)
            },
            onRemaining = { left ->
                // 中途取消没有完成回调，失败和未执行的作品仍需留在原分页。
                if (!completed && left.size < targets.size) reconcile(targets - left)
                if (query.value === filter) remaining(left)
            },
        ) { result ->
            completed = true
            reconcile(result.succeeded)
            if (query.value === filter) {
                if (action != BatchOperation.DOWNLOAD && result.succeeded.isNotEmpty() && result.failed.isEmpty()) {
                    load(scope, filter, refresh = true)
                }
                report(result)
            }
        }
    }
}
