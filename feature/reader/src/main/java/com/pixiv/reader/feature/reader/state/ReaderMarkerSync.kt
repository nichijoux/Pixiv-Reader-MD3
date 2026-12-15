package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.ToggleUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ReaderMarkerSync(
    private val scope: CoroutineScope,
    private val write: suspend (page: Int?) -> Unit,
) {
    val state = MutableStateFlow(ToggleUiState.OFF)
    private val writes = Mutex()
    private var pending: Job? = null
    private var edited = false
    private var lastPage: Int? = null

    fun restore(page: Int?) {
        if (edited || state.value.inFlight) return
        lastPage = page
        state.value = ToggleUiState.from(page != null)
    }

    suspend fun set(page: Int?) {
        edited = true
        pending?.cancel()
        writes.withLock {
            write(page)
            lastPage = page
        }
    }

    fun schedule(page: Int) {
        if (state.value != ToggleUiState.ON) return
        pending?.cancel()
        pending = scope.launch {
            delay(3_000)
            writes.withLock {
                if (state.value != ToggleUiState.ON || lastPage == page) return@withLock
                // 只撤销等待中的任务，已发出的更新必须先结束，随后才能提交手动移除。
                pending = null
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
    }
}
