package com.pixiv.reader.core.ui.state

import com.pixiv.api.Pageable
import com.pixiv.reader.core.common.model.PageWindow
import com.pixiv.reader.core.common.model.shouldLoadFeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 通用游标分页状态（基于 pixiv next_url）。
 * keySelector：可选去重键，相同非空键保留首次出现项，空键项全部保留。
 */
class PagedState<T>(
    private val ranked: Boolean = false,
    private val accepts: ((T) -> Boolean)? = null,
    private val keySelector: ((T) -> Any?)? = null,
) {

    private val _items = MutableStateFlow<List<T>>(emptyList())
    private val _isLoading = MutableStateFlow(false)
    private val _isLoadingMore = MutableStateFlow(false)
    private val _hasMore = MutableStateFlow(true)
    private val _error = MutableStateFlow<String?>(null)
    private val _isStale = MutableStateFlow(false)
    private val _hasPage = MutableStateFlow(false)
    val hasPage = _hasPage.asStateFlow()
    private val _ranks = MutableStateFlow<List<Int>>(emptyList())
    val ranks = _ranks.asStateFlow()

    val items: StateFlow<List<T>> = _items.asStateFlow()
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()
    val error: StateFlow<String?> = _error.asStateFlow()

    /** 当前内容是否来自快照预填（秒开场景；后台刷新成功后自动清除）。 */
    val isStale: StateFlow<Boolean> = _isStale.asStateFlow()

    private var next: String? = null
    private var nextFetch: (suspend (String) -> Pageable<T>)? = null

    /**
     * 首载刷新和 [reset] 均作废旧代次，避免旧续页覆盖新数据或复位新请求的加载状态。
     */
    private var generation = 0
    // 请求发起即废弃旧响应，只有实际换表才废弃旧撤销。
    private var contentGeneration = 0
    private var refreshing = false
    private var knownKeys = mutableSetOf<Any>()
    private var visited = mutableSetOf<String>()
    private var rawCount = 0
    private val snapshotLock by lazy(LazyThreadSafetyMode.NONE) { Mutex() }

    fun needsInitialLoad(refresh: Boolean = false): Boolean = shouldLoadFeed(
        loaded = nextFetch != null,
        busy = refreshing || _isLoading.value || _isLoadingMore.value,
        refresh = refresh,
        stale = _isStale.value,
        failedInitial = _error.value != null && _items.value.isEmpty() && next == null,
    )

    suspend fun loadFirstPage(
        refresh: Boolean,
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
    ) {
        if (refresh) reset()
        loadInitial(fetch, fetchNext)
    }

    /**
     * 保留已有列表的静默刷新：失败时不清空已展示内容，返回 `Result` 供调用方弹错误通知。
     */
    suspend fun refreshPreserving(
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
        saveSnapshot: (suspend (List<T>, String?) -> Unit)? = null,
    ): Result<Unit> {
        val gen = ++generation
        refreshing = true
        _isLoadingMore.value = false
        val hadItems = _items.value.isNotEmpty()
        _isLoading.value = !hadItems
        _error.value = null
        return try {
            val page = readPage(gen, fetch, fetchNext) ?: return Result.success(Unit)
            replacePage(page, fetchNext)
            if (saveSnapshot != null) {
                try {
                    snapshotLock.withLock {
                        if (gen == generation) saveSnapshot(page.items, page.cursor)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 快照失败不改变已发布的网络结果。
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (gen != generation) return Result.success(Unit)
            if (!hadItems) {
                _error.value = e.message.orEmpty()
                _hasMore.value = false
            }
            Result.failure(e)
        } finally {
            if (gen == generation) {
                refreshing = false
                _isLoading.value = false
            }
        }
    }

    /** 只恢复被移除的条目，保留后续分页。刷新成功或切换查询后旧撤销失效。 */
    fun removeByKey(key: Any): (() -> Unit)? {
        val select = keySelector ?: return null
        val list = _items.value
        val index = list.indexOfFirst { select(it) == key }
        if (index < 0) return null
        val removed = list[index]
        val gen = contentGeneration
        knownKeys.remove(key)
        val rank = _ranks.value.getOrNull(index)
        if (rank != null) _ranks.value = _ranks.value.toMutableList().apply { removeAt(index) }
        _items.value = list.toMutableList().apply { removeAt(index) }
        return restore@{
            if (gen != contentGeneration) return@restore
            val current = _items.value
            if (!knownKeys.add(key)) return@restore
            if (rank != null) _ranks.value = _ranks.value.toMutableList().apply { add(index.coerceAtMost(size), rank) }
            _items.value = current.toMutableList().apply { add(index.coerceAtMost(size), removed) }
        }
    }

    /** 加载中重复调用直接忽略；失败置 error 并停用加载更多。 */
    suspend fun loadInitial(
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
    ) {
        if (_isLoading.value) return
        val gen = ++generation
        refreshing = false
        _isLoading.value = true
        _isLoadingMore.value = false
        _error.value = null
        try {
            val page = readPage(gen, fetch, fetchNext) ?: return
            // 首页始终替换快照或旧分页，去重仅针对本次返回的数据。
            replacePage(page, fetchNext)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (gen != generation) return
            _error.value = e.message.orEmpty()
            _hasMore.value = false
        } finally {
            // 过期代次不复位 isLoading（新代次的加载由新调用自己管理）
            if (gen == generation) _isLoading.value = false
        }
    }

    /** 用上次返回的 next_url 追加；失败仅报错，不清空已有数据。 */
    suspend fun loadMore() {
        val url = next ?: return
        if (refreshing || !_hasMore.value || _isLoading.value || _isLoadingMore.value) return
        val gen = generation
        val fetcher = nextFetch ?: return
        _isLoadingMore.value = true
        // 启动续页前清除旧分页错误，避免失败状态残留阻塞按钮交互或触发异常状态。
        _error.value = null
        try {
            val page = readPage(gen, { fetcher(url) }, fetcher, url) ?: return
            visited.addAll(page.consumed)
            knownKeys.addAll(page.keys)
            rawCount += page.rawCount
            if (ranked) _ranks.value += page.ranks
            if (page.items.isNotEmpty()) _items.value += page.items
            next = page.cursor
            _hasMore.value = next != null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (gen != generation) return
            _error.value = e.message.orEmpty()
        } finally {
            // 过期代次不复位 isLoadingMore（新代次的标志由 reset 清空/自身管理）
            if (gen == generation) _isLoadingMore.value = false
        }
    }

    private suspend fun readPage(
        gen: Int,
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
        start: String? = null,
    ): PageWindow<T, Any>? {
        val window = PageWindow(
            start, if (start == null) emptySet() else visited, if (start == null) emptySet() else knownKeys,
            keySelector, accepts, if (!ranked) null else if (start == null) 0 else rawCount,
        )
        var response = fetch()
        while (true) {
            currentCoroutineContext().ensureActive()
            if (gen != generation) return null
            if (!window.append(response.items, response.nextPageUrl)) return window
            response = fetchNext(requireNotNull(window.cursor))
        }
    }

    private fun replacePage(page: PageWindow<T, Any>, fetchNext: (suspend (String) -> Pageable<T>)?) {
        contentGeneration++
        visited = page.consumed
        knownKeys = page.keys
        rawCount = page.rawCount
        _ranks.value = page.ranks
        _items.value = page.items
        next = page.cursor
        nextFetch = fetchNext
        _hasMore.value = next != null
        _hasPage.value = true
        _isStale.value = false
    }

    /**
     * 复位游标与列表并作废旧代次：使 reset + loadInitial 在任意状态（含首载未完成）都真正重拉，
     * 而不是被幂等忽略。
     */
    fun reset() {
        generation++
        contentGeneration++
        refreshing = false
        knownKeys.clear()
        visited.clear()
        rawCount = 0
        _ranks.value = emptyList()
        nextFetch = null
        next = null
        _hasPage.value = false
        _items.value = emptyList()
        _error.value = null
        _hasMore.value = true
        _isLoading.value = false
        _isStale.value = false
        // 在途 loadMore 属于旧代次：清标志让新查询的 loadMore 不被旧请求阻塞
        _isLoadingMore.value = false
    }

    /** 已有内容时忽略快照。提供续页请求后，首屏刷新失败仍可沿用快照游标。 */
    fun restoreSnapshot(
        items: List<T>,
        nextUrl: String?,
        fetchNext: (suspend (String) -> Pageable<T>)? = null,
    ) {
        // 网络成功时即使整页被过滤也已接管游标，迟到的快照只能在 reset 之后重新预填。
        if (nextFetch != null || _items.value.isNotEmpty() || refreshing || _isLoading.value || _isLoadingMore.value) return
        // 老快照可能保存了重复键，首次展示前沿用首页去重规则。
        val page = PageWindow(keyOf = keySelector, accepts = accepts, rankOffset = if (ranked) 0 else null)
        page.append(items, nextUrl)
        replacePage(page, fetchNext)
        _isStale.value = page.items.isNotEmpty()
    }
}
