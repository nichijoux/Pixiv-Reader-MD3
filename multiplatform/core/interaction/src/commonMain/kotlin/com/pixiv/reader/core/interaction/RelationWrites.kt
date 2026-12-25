package com.pixiv.reader.core.interaction

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 登录代次区分同账号重登，连接标识只在本次进程中比较。 */
data class InteractionVersion(val generation: Long, val connection: Any)

data class RelationChange(val enabled: Boolean, val privateOnly: Boolean = false, val tags: List<String> = emptyList())

// 失败和空响应也会驱动提示或重试。等到挂起操作返回时，统一丢弃旧账号或旧连接的结果。
internal suspend inline fun <T> checkResultOwner(current: () -> Boolean, block: () -> T): T {
    try {
        return block()
    } finally {
        currentCoroutineContext().ensureActive()
        if (!current()) throw CancellationException("Interaction changed")
    }
}

/** 相邻的同一意图共享结果。明确的反向操作排队，轮到时才取回滚值。 */
class RelationWrites<K : Any>(private val version: () -> InteractionVersion) {
    private class Request(val change: RelationChange, val version: InteractionVersion) {
        val result = CompletableDeferred<Result<Unit>>()
    }

    private data class Queue(val lock: Mutex, val requests: List<Request>)

    private val queues = MutableStateFlow<Map<K, Queue>>(emptyMap())

    fun clear() {
        queues.value = emptyMap()
    }

    fun busy(key: K) = key in queues.value

    suspend fun submit(
        key: K,
        change: RelationChange,
        current: () -> Boolean,
        publish: (enabled: Boolean, busy: Boolean) -> Unit,
        onConfirmed: () -> Unit = {},
        send: suspend () -> Unit,
    ): Result<Unit> {
        currentCoroutineContext().ensureActive()
        val request = Request(change, version())
        val queue = register(key, request)
        val preceding = queue.requests.last()
        if (preceding !== request) {
            return checkResultOwner({ preceding.version == version() }) { preceding.result.await() }
        }
        try {
            val result = queue.lock.withLock {
                fun owned() = queues.value[key]?.lock === queue.lock
                if (!owned() || request.version != version()) throw CancellationException("Interaction changed")
                val previous = current()
                var confirmed = false
                publish(change.enabled, true)
                try {
                    // 同一连接只清空覆盖值时仍向原调用方返回请求错误，但绝不再写回已清空的队列。
                    checkResultOwner({ request.version == version() }) { send() }
                    if (!owned()) throw CancellationException("Interaction cleared")
                    onConfirmed()
                    confirmed = true
                    Result.success(Unit)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Exception) {
                    Result.failure(failure)
                } finally {
                    if (owned()) publish(if (confirmed) change.enabled else previous, false)
                }
            }
            request.result.complete(result)
            return result
        } catch (failure: Throwable) {
            request.result.completeExceptionally(failure)
            throw failure
        } finally {
            queues.update { active ->
                val entry = active[key]
                if (entry?.lock !== queue.lock) active
                else if (entry.requests.size == 1) active - key
                else active + (key to entry.copy(requests = entry.requests - request))
            }
        }
    }

    private fun register(key: K, request: Request): Queue {
        while (true) {
            val active = queues.value
            val existing = active[key]
            val last = existing?.requests?.last()
            if (last != null && last.version == request.version && last.change == request.change &&
                !last.result.isCompleted
            ) return existing
            val next = Queue(existing?.lock ?: Mutex(), existing?.requests.orEmpty() + request)
            if (queues.compareAndSet(active, active + (key to next))) return next
        }
    }
}
