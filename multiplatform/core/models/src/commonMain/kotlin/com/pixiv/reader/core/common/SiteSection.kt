package com.pixiv.reader.core.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// 每个站点分区独立取消、重试。切换目标清空旧数据，同一目标刷新失败则继续显示原内容。
class SiteSection<T>(
    private val scope: CoroutineScope,
    private val refreshFailed: () -> Unit = {},
) {
    private var job: Job? = null
    private val _result = MutableStateFlow<LoadState<T>>(LoadState.Loading)
    private val _refreshing = MutableStateFlow(false)
    val result = _result.asStateFlow()
    val refreshing = _refreshing.asStateFlow()

    fun reset() {
        job?.cancel()
        job = null
        _result.value = LoadState.Loading
        _refreshing.value = false
    }

    fun load(refresh: Boolean = false, fetch: suspend () -> T) {
        if (job?.isActive == true) return
        val keep = refresh && _result.value is LoadState.Content
        if (!keep) _result.value = LoadState.Loading
        _refreshing.value = keep
        job = scope.launch {
            try {
                val value = fetch()
                ensureActive()
                _result.value = LoadState.Content(value)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                if (keep) refreshFailed() else _result.value = LoadState.Error()
            } finally {
                if (isActive) _refreshing.value = false
            }
        }
    }
}
