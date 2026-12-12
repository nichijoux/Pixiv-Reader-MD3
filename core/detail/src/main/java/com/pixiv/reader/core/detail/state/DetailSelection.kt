package com.pixiv.reader.core.detail.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class DetailSelection(initialId: Long) {
    private val selected = MutableStateFlow(initialId)
    val id = selected.asStateFlow()
    private var generation = 0L

    fun switchTo(id: Long): Boolean {
        if (id <= 0 || selected.value == id) return false
        generation++
        selected.value = id
        return true
    }

    // A → B → A 时作品 ID 又相同，第一次访问的异步结果仍然属于旧页面。
    fun currentCheck(): () -> Boolean {
        val expected = generation
        return { expected == generation }
    }
}
