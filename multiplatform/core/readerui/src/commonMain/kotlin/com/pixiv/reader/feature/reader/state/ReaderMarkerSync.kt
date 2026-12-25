package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.ToggleUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ReaderMarkerSync(
    private val scope: CoroutineScope,
    private val writes: Mutex = Mutex(),
    private val current: () -> Boolean = { true },
    private val write: suspend (page: Int?) -> Unit,
) {
    val state = MutableStateFlow(ToggleUiState.OFF)
    private var pending: Job? = null
    private var pendingPage: Int? = null
    private var edited = false
    private var closed = false
    val active get() = !closed && current()
    private var lastPage: Int? = null
    private var latestUserPage: Int? = null

    fun restore(page: Int?) {
        if (!active || edited || state.value.inFlight) return
        lastPage = page
        state.value = ToggleUiState.from(page != null)
        if (page != null) latestUserPage?.let { schedule(it) }
    }

    suspend fun set(page: Int?) {
        if (!active) throw CancellationException()
        edited = true
        cancelPending()
        writes.withLock {
            if (!active) throw CancellationException()
            write(page)
            if (!active) throw CancellationException()
            lastPage = page
        }
    }

    fun schedule(page: Int, userInitiated: Boolean = true) {
        if (!userInitiated || !active) return
        latestUserPage = page
        if (state.value == ToggleUiState.ON) queue(page, debounce = true)
    }

    fun flush() {
        if (!active) return
        pendingPage?.let { queue(it, debounce = false) }
    }

    // 离开章节可提交已确认标记的最后一次移动。迟到的查询、离线文档或旧连接不能再排队。
    fun close() {
        if (closed) return
        if (current()) flush() else cancelPending()
        closed = true
    }

    private fun cancelPending() {
        pending?.cancel()
        pending = null
        pendingPage = null
    }

    private fun queue(page: Int, debounce: Boolean) {
        cancelPending()
        pendingPage = page
        val job = scope.launch(start = CoroutineStart.LAZY) {
            if (debounce) delay(3_000)
            writes.withLock {
                // 只有尚未提交的更新能取消；已发出的请求须在同一个锁里先完成。
                pending = null
                pendingPage = null
                if (!current() || state.value != ToggleUiState.ON || lastPage == page) return@withLock
                try {
                    write(page)
                    if (active) lastPage = page
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 自动同步失败保留原页码，下次翻页再试。
                }
            }
        }
        pending = job
        job.start()
    }
}
