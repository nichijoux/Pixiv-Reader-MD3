package com.pixiv.reader.core.common.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 保留同步读取语义，订阅随调用方结束，不为每个兼容字段再启动一个收集协程。 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
fun <S, T> StateFlow<S>.selectState(read: (S) -> T): StateFlow<T> = object : StateFlow<T> {
    override val value get() = read(this@selectState.value)
    override val replayCache get() = listOf(value)
    override suspend fun collect(collector: FlowCollector<T>): Nothing {
        this@selectState.map(read).distinctUntilChanged().collect(collector)
        error("StateFlow closed")
    }
}

data class PageBatch<T>(val rows: List<T?>?, val cursor: String?, val header: T? = null)

data class PageSnapshot<T>(
    val items: List<T> = emptyList(),
    val cursor: String? = null,
    val header: T? = null,
    val ranks: List<Int> = emptyList(),
    val rawCount: Int = 0,
    val hasPage: Boolean = false,
    val stale: Boolean = false,
    val loading: Boolean = false,
    val appending: Boolean = false,
    val refreshing: Boolean = false,
    val failure: Throwable? = null,
) {
    val busy get() = loading || appending || refreshing
    val hasMore get() = cursor != null || !hasPage && failure == null
    val error get() = failure?.let { it.message.orEmpty() }
}

/** 每个查询由宿主在 UI 调度器上串行驱动。只有完整窗口可以提交键、名次和游标。 */
class PageController<T>(
    private val ranked: Boolean = false,
    private val accepts: ((T) -> Boolean)? = null,
    private val keyOf: ((T) -> Any?)? = null,
) {
    private val mutable = MutableStateFlow(PageSnapshot<T>())
    val state = mutable.asStateFlow()
    val items = state.selectState { it.items }
    val hasMore = state.selectState { it.hasMore }
    val error = state.selectState { it.error }
    val isStale = state.selectState { it.stale }
    private var page by mutable::value
    private var generation = 0L
    // 下一页可能再次带回同一个键。每次单项删除只允许本次的撤销回调恢复它。
    private var removals: MutableMap<Any, Any>? = null
    // 连续删除后下标会移动。榜单已有原始名次，普通列表仅在首次可撤销删除时记录顺序。
    private var order: MutableList<Int>? = null
    private var known = mutableSetOf<Any>()
    private var visited = mutableSetOf<String>()
    private var next: (suspend (String) -> PageBatch<T>)? = null
    private val snapshotLock by lazy(LazyThreadSafetyMode.NONE) { Mutex() }
    private var restored = false
    private var pendingSave: Job? = null
    private var closed = false

    fun needsInitialLoad(refresh: Boolean = false, selected: Boolean = true): Boolean = !closed && shouldLoadFeed(
        loaded = next != null, busy = page.busy, selected = selected, refresh = refresh, stale = page.stale,
        failedInitial = page.failure != null && page.items.isEmpty() && page.cursor == null,
    )

    fun reset() {
        generation++
        removals = null
        pendingSave?.cancel()
        order = null
        known.clear()
        visited.clear()
        next = null
        restored = false
        page = PageSnapshot()
    }

    fun invalidate() {
        closed = true
        reset()
    }

    fun restoreSnapshot(batch: PageBatch<T>, fetchNext: (suspend (String) -> PageBatch<T>)? = null) {
        if (closed || page.hasPage || page.busy) return
        restore(batch, fetchNext)
    }

    private fun restore(batch: PageBatch<T>, fetchNext: (suspend (String) -> PageBatch<T>)?) {
        val window = PageWindow(keyOf = keyOf, accepts = accepts, rankOffset = if (ranked) 0 else null)
        window.append(batch.rows, batch.cursor)
        replace(window, fetchNext, batch.visibleHeader(), stale = window.items.isNotEmpty(), restoring = true)
    }

    private fun PageBatch<T>.visibleHeader() = header?.takeIf { accepts?.invoke(it) != false }

    suspend fun first(
        fetch: suspend () -> PageBatch<T>,
        fetchNext: suspend (String) -> PageBatch<T>,
        preserve: Boolean = false,
        showRefreshError: Boolean = false,
        restoreSnapshot: (suspend () -> PageBatch<T>?)? = null,
        saveSnapshot: (suspend (List<T>, String?) -> Unit)? = null,
    ): Result<Unit> {
        if (closed || !preserve && page.loading) return Result.success(Unit)
        val request = ++generation
        page = page.copy(loading = !preserve || page.items.isEmpty(), refreshing = preserve,
            appending = false, failure = null)
        try {
            if (restoreSnapshot != null && !restored && !page.hasPage) {
                val cached = optional { snapshotLock.withLock { restoreSnapshot() } }
                currentCoroutineContext().ensureActive()
                if (request != generation) return Result.success(Unit)
                restored = true
                if (cached != null) restore(cached, fetchNext)
            }
            val window = read(request, fetch, fetchNext) ?: return Result.success(Unit)
            replace(window.first, fetchNext, window.second)
            if (saveSnapshot != null) optional {
                snapshotLock.withLock {
                    if (request != generation) return@withLock
                    // 换过滤条件时连同已排队的旧快照一起取消，避免覆盖新控制器的首屏。
                    try {
                        coroutineScope {
                            pendingSave = launch { saveSnapshot(window.first.items, window.first.cursor) }
                        }
                    } finally {
                        pendingSave = null
                    }
                }
            }
            return Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (request != generation) return Result.success(Unit)
            if (!preserve || page.items.isEmpty() || showRefreshError) {
                page = page.copy(failure = e, cursor = page.cursor.takeIf { preserve })
            }
            return Result.failure(e)
        } finally {
            if (request == generation) page = page.copy(loading = false, refreshing = false)
        }
    }

    suspend fun more() {
        val url = page.cursor ?: return
        val fetch = next ?: return
        if (closed || page.busy) return
        val request = generation
        page = page.copy(appending = true, failure = null)
        try {
            val (window, header) = read(request, { fetch(url) }, fetch, url) ?: return
            visited.addAll(window.consumed)
            removals?.keys?.removeAll(window.keys)
            known.addAll(window.keys)
            order?.let { slots -> for (i in window.items.indices) slots.add(page.rawCount + i) }
            page = page.copy(
                items = if (window.items.isEmpty()) page.items else page.items + window.items,
                ranks = if (ranked) page.ranks + window.ranks else emptyList(),
                rawCount = page.rawCount + window.rawCount,
                cursor = window.cursor, header = header,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (request == generation) page = page.copy(failure = e)
        } finally {
            if (request == generation) page = page.copy(appending = false)
        }
    }

    private suspend fun read(
        request: Long,
        fetch: suspend () -> PageBatch<T>,
        fetchNext: suspend (String) -> PageBatch<T>,
        start: String? = null,
    ): Pair<PageWindow<T, Any>, T?>? {
        val window = PageWindow(
            start, if (start == null) emptySet() else visited, if (start == null) emptySet() else known,
            keyOf, accepts, if (!ranked) null else if (start == null) 0 else page.rawCount,
        )
        var header = if (start == null) null else page.header
        var response = fetch()
        while (true) {
            currentCoroutineContext().ensureActive()
            if (request != generation) return null
            if (header == null) header = response.visibleHeader()
            if (!window.append(response.rows, response.cursor)) return window to header
            response = fetchNext(requireNotNull(window.cursor))
        }
    }

    private fun replace(
        window: PageWindow<T, Any>,
        fetchNext: (suspend (String) -> PageBatch<T>)?,
        header: T?,
        stale: Boolean = false,
        restoring: Boolean = false,
    ) {
        removals = null
        order = null
        visited = window.consumed
        known = window.keys
        next = fetchNext
        page = PageSnapshot(
            window.items, window.cursor, header, window.ranks, window.rawCount,
            hasPage = true, stale = stale,
            refreshing = restoring && (page.refreshing || page.loading && window.items.isNotEmpty()),
            loading = restoring && page.loading && window.items.isEmpty(),
        )
    }

    fun update(item: T) {
        val select = keyOf ?: return
        val key = select(item) ?: return
        val index = page.items.indexOfFirst { select(it) == key }
        if (index >= 0) page = page.copy(items = page.items.toMutableList().apply { set(index, item) })
    }

    private fun positions() = if (ranked) page.ranks.toMutableList() else order ?: MutableList(page.items.size) { it }

    private fun publish(items: List<T>, positions: MutableList<Int>?) {
        if (!ranked) order = positions
        page = page.copy(items = items, ranks = if (ranked) positions.orEmpty() else emptyList())
    }

    /** 批次只发布一次，后续页仍按原始行数计算名次。 */
    fun removeByKeys(keys: Set<Any>) {
        val select = keyOf ?: return
        if (keys.none(known::contains)) return
        val items = ArrayList<T>(page.items.size)
        val retained = if (ranked || order != null) ArrayList<Int>(page.items.size) else null
        page.items.forEachIndexed { index, item ->
            val key = select(item)
            if (key == null || key !in keys) {
                items.add(item)
                retained?.add((order ?: page.ranks)[index])
            }
        }
        known.removeAll(keys)
        publish(items, retained)
    }

    /** 撤销跟随内容代次。追加和失败的静默刷新不作废撤销，整表替换和换查询才作废。 */
    fun removeByKey(key: Any): (() -> Unit)? {
        val select = keyOf ?: return null
        val index = page.items.indexOfFirst { select(it) == key }
        if (index < 0) return null
        val removed = page.items[index]
        val slots = positions()
        val position = slots.removeAt(index)
        val token = Any()
        val pending = removals ?: mutableMapOf<Any, Any>().also { removals = it }
        pending[key] = token
        known.remove(key)
        publish(page.items.toMutableList().apply { removeAt(index) }, slots)
        return restore@{
            if (removals?.get(key) !== token) return@restore
            removals?.remove(key)
            if (!known.add(key)) return@restore
            val current = positions()
            val insertAt = current.binarySearch(position).inv()
            current.add(insertAt, position)
            publish(page.items.toMutableList().apply { add(insertAt, removed) }, current)
        }
    }
}

suspend fun <T> optional(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
