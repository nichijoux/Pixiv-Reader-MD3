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

internal class ReaderMarkerSync(
    private val scope: CoroutineScope,
    private val writes: Mutex = Mutex(),
    private val write: suspend (page: Int?) -> Unit,
) {
    val state = MutableStateFlow(ToggleUiState.OFF)
    private var pending: Job? = null
    private var pendingPage: Int? = null
    private var edited = false
    private var lastPage: Int? = null
    private var latestUserPage: Int? = null

    fun restore(page: Int?) {
        if (edited || state.value.inFlight) return
        lastPage = page
        state.value = ToggleUiState.from(page != null)
        if (page != null) latestUserPage?.let { schedule(it) }
    }

    suspend fun set(page: Int?) {
        edited = true
        cancelPending()
        writes.withLock {
            write(page)
            lastPage = page
        }
    }

    fun schedule(page: Int, userInitiated: Boolean = true) {
        if (!userInitiated) return
        latestUserPage = page
        if (state.value == ToggleUiState.ON) queue(page, debounce = true)
    }

    fun flush() {
        pendingPage?.let { queue(it, debounce = false) }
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
                if (state.value != ToggleUiState.ON || lastPage == page) return@withLock
                try {
                    write(page)
                    lastPage = page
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
