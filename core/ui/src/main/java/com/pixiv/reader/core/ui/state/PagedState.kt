package com.pixiv.reader.core.ui.state

import com.pixiv.api.Pageable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 通用游标分页状态（基于 pixiv next_url）。
 * keySelector：可选去重键，相同非空键保留首次出现项，空键项全部保留。
 */
class PagedState<T>(private val keySelector: ((T) -> Any?)? = null) {

    private val _items = MutableStateFlow<List<T>>(emptyList())
    private val _isLoading = MutableStateFlow(false)
    private val _isLoadingMore = MutableStateFlow(false)
    private val _hasMore = MutableStateFlow(true)
    private val _error = MutableStateFlow<String?>(null)
    private val _isStale = MutableStateFlow(false)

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
    private var knownKeys: HashSet<Any>? = null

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
    ): Result<Unit> {
        val gen = ++generation
        refreshing = true
        _isLoadingMore.value = false
        val hadItems = _items.value.isNotEmpty()
        _isLoading.value = !hadItems
        _error.value = null
        return try {
            val page = fetch()
            if (gen != generation) return Result.success(Unit)
            replacePage(page, fetchNext)
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (gen == generation && !hadItems) {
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

    /** 乐观局部变更当前列表条目（如取消收藏/撤销恢复/发评插头），不丢失分页游标。 */
    fun updateItems(transform: (List<T>) -> List<T>) {
        val updated = transform(_items.value)
        knownKeys = null
        _items.value = updated
    }

    /** 只恢复被移除的条目，保留后续分页。刷新成功或切换查询后旧撤销失效。 */
    fun removeByKey(key: Any): (() -> Unit)? {
        val select = keySelector ?: return null
        val list = _items.value
        val index = list.indexOfFirst { select(it) == key }
        if (index < 0) return null
        val removed = list[index]
        val gen = contentGeneration
        knownKeys?.remove(key)
        _items.value = list.toMutableList().apply { removeAt(index) }
        return restore@{
            if (gen != contentGeneration) return@restore
            val current = _items.value
            val keys = knownKeys
            if (keys != null) {
                if (!keys.add(key)) return@restore
            } else if (current.any { select(it) == key }) return@restore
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
            val page = fetch()
            if (gen != generation) return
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
            val page = fetcher(url)
            // reset 后（新搜索）旧代次结果必须丢弃：否则旧查询第 2 页会混入新结果
            if (gen != generation) return
            _items.value = mergePage(_items.value, page.items)
            next = page.nextPageUrl
            _hasMore.value = page.nextPageUrl != null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (gen != generation) return
            _error.value = e.message.orEmpty()
        } finally {
            // 过期代次不复位 isLoadingMore（新代次的标志由 reset 清空/自身管理）
            if (gen == generation) _isLoadingMore.value = false
        }
    }

    private fun replacePage(page: Pageable<T>, fetchNext: suspend (String) -> Pageable<T>) {
        val first = mergePage(emptyList(), page.items)
        contentGeneration++
        _items.value = first
        next = page.nextPageUrl
        nextFetch = fetchNext
        _hasMore.value = next != null
        _isStale.value = false
    }

    private fun mergePage(existing: List<T>, incoming: List<T>): List<T> {
        val select = keySelector ?: return if (existing.isEmpty()) incoming else existing + incoming
        val keys = if (existing.isEmpty()) HashSet() else knownKeys ?: existing.mapNotNullTo(HashSet(), select)
        // 提取键失败时丢弃半成品索引，下次从已发布列表重建。
        knownKeys = null
        val added = incoming.filter { item -> select(item)?.let(keys::add) ?: true }
        knownKeys = keys
        return when {
            added.isEmpty() -> existing
            existing.isEmpty() -> added
            else -> existing + added
        }
    }

    /**
     * 复位游标与列表并作废旧代次：使 reset + loadInitial 在任意状态（含首载未完成）都真正重拉，
     * 而不是被幂等忽略。
     */
    fun reset() {
        generation++
        contentGeneration++
        refreshing = false
        knownKeys = null
        nextFetch = null
        next = null
        _items.value = emptyList()
        _error.value = null
        _hasMore.value = true
        _isLoading.value = false
        _isStale.value = false
        // 在途 loadMore 属于旧代次：清标志让新查询的 loadMore 不被旧请求阻塞
        _isLoadingMore.value = false
    }

    /**
     * 快照预填（冷启动秒开）：已有内容时忽略以免覆盖活动中的分页；loadInitial 成功后清除 stale。
     */
    fun restoreSnapshot(items: List<T>, nextUrl: String?) {
        if (_items.value.isNotEmpty()) return
        // 老快照可能保存了重复键，首次展示前沿用首页去重规则。
        contentGeneration++
        _items.value = mergePage(emptyList(), items)
        next = nextUrl
        _hasMore.value = nextUrl != null
        _isStale.value = items.isNotEmpty()
    }
}
