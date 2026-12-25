package com.pixiv.reader.core.detail.state

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class DetailSelection(initialId: Long, private var type: String = "illust") {
    private val selected = MutableStateFlow(initialId)
    val id = selected.asStateFlow()
    private var generation = 0L
    private var request = 0L

    fun switchTo(id: Long, kind: String = type): Boolean {
        if (id <= 0 || (selected.value == id && type == kind)) return false
        generation++
        type = kind
        selected.value = id
        return true
    }

    // 重试只淘汰上一次读取，不作废仍在提交的收藏、评论等写操作。
    suspend fun <T> load(
        fetch: suspend (Long) -> T,
        show: suspend (T, current: () -> Boolean) -> Unit,
        failed: (Exception) -> Unit,
    ) {
        val target = selected.value
        if (target <= 0) return
        val visit = currentCheck()
        val ticket = ++request
        val current = { visit() && request == ticket }
        try {
            val value = fetch(target)
            currentCoroutineContext().ensureActive()
            if (current()) show(value, current)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (current()) failed(e)
        }
    }

    // A → B → A 时作品 ID 又相同，第一次访问的异步结果仍然属于旧页面。
    fun currentCheck(): () -> Boolean {
        val expected = generation
        return { expected == generation }
    }
}
