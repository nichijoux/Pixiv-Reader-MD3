package com.pixiv.reader.core.common.model

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** 只调度所选频道。下拉遇到同频道的在途首载时沿用请求，并把失败反馈给下拉操作。 */
class FeedRequests<K> {
    private val pending = mutableMapOf<K, Job>()
    private val pulling = MutableStateFlow(emptySet<K>())
    val refreshing = pulling.asStateFlow()

    fun cancel(key: K) {
        pending.remove(key)?.cancel()
        pulling.value -= key
    }

    fun <T> submit(
        scope: CoroutineScope,
        key: K,
        page: PageController<T>,
        refresh: Boolean = false,
        force: Boolean = false,
        fetch: suspend (String?) -> PageBatch<T>,
        restore: (suspend () -> PageBatch<T>?)? = null,
        save: (suspend (List<T>, String?) -> Unit)? = null,
        showRefreshError: Boolean = false,
        onFailure: suspend (Throwable) -> Unit = {},
        onSuccess: (Boolean) -> Unit = {},
    ) {
        pending[key]?.let {
            if (it.isActive) {
                if (refresh) pulling.value += key
                return
            }
            cancel(key)
        }
        if (!page.needsInitialLoad(refresh || force) && !(force && page.state.value.appending)) return
        if (refresh) pulling.value += key
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val result = page.first(
                { fetch(null) }, { fetch(it) }, preserve = true, showRefreshError = showRefreshError,
                restoreSnapshot = restore, saveSnapshot = save,
            )
            ensureActive()
            if (pending[key] !== coroutineContext.job) return@launch
            val userRefresh = key in pulling.value
            result.onSuccess { onSuccess(userRefresh) }.onFailure { if (userRefresh) onFailure(it) }
        }
        pending[key] = job
        job.start()
        // 首次调度前取消时不会进入协程体。旧请求结束不能清除替代它的新请求。
        job.invokeOnCompletion {
            if (pending[key] === job) {
                pending.remove(key)
                pulling.value -= key
            }
        }
    }
}

/** 热门标签与列表并行。缓存可先展示，联网成功后不再接收迟到的磁盘结果。 */
class TrendingTags<T> {
    private val mutable = MutableStateFlow(emptyList<T>())
    val tags = mutable.asStateFlow()
    private var loaded = false
    private var request: Job? = null
    private var disk: Job? = null

    fun load(
        scope: CoroutineScope,
        refresh: Boolean = false,
        restore: (suspend () -> List<T>?)? = null,
        fetch: suspend () -> List<T>,
    ) {
        if (!shouldLoadFeed(loaded, request?.isActive == true, refresh = refresh)) return
        if (disk == null && restore != null) disk = scope.launch {
            val cached = optional(restore) ?: return@launch
            ensureActive()
            if (!loaded) mutable.value = cached
        }
        request = scope.launch {
            val fresh = optional(fetch) ?: return@launch
            ensureActive()
            disk?.cancel()
            loaded = true
            mutable.value = fresh
        }
    }
}

/** 对一个固定查询同时提供 UI 作用域调度和调用方可等待的加载入口。 */
open class FeedChannel<T>(
    val pages: PageController<T>,
    private val restore: (suspend () -> PageBatch<T>?)? = null,
    private val save: (suspend (List<T>, String?) -> Unit)? = null,
    private val showRefreshError: Boolean = false,
    private val fetch: suspend (String?) -> PageBatch<T>,
) {
    val state = pages.state
    private val requests = FeedRequests<Unit>()
    val refreshing = requests.refreshing.selectState { it.isNotEmpty() }

    fun request(scope: CoroutineScope, refresh: Boolean = false) =
        submit(requests, scope, Unit, refresh, force = refresh)

    internal fun <K> submit(
        owner: FeedRequests<K>, scope: CoroutineScope, key: K, refresh: Boolean, force: Boolean,
        failed: suspend (Throwable) -> Unit = {},
    ) = owner.submit(
        scope, key, pages, refresh, force, fetch, restore, save, showRefreshError, onFailure = failed,
    )

    fun invalidate() {
        requests.cancel(Unit)
        pages.invalidate()
    }

    suspend fun select(selected: Boolean, refresh: Boolean = false) {
        if (pages.needsInitialLoad(refresh, selected)) load()
    }

    suspend fun load(more: Boolean = false) {
        if (more) return pages.more()
        pages.first(
            fetch = { fetch(null) }, fetchNext = { fetch(it) },
            preserve = true, showRefreshError = showRefreshError, restoreSnapshot = restore, saveSnapshot = save,
        )
    }
}
