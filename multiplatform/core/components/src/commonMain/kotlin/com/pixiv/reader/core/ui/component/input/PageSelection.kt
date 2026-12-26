package com.pixiv.reader.core.ui.component.input

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 选择限定在当前结果页。切换查询换用新实例，迟到的批量结果只能修改旧实例。 */
class PageSelection<K : Any> {
    var keys by mutableStateOf(emptySet<K>())
    var running by mutableStateOf(false)

    fun toggle(key: K) {
        if (!running) keys = if (key in keys) keys - key else keys + key
    }

    fun toggleAll(visible: Set<K>) {
        if (!running) keys = if (keys.containsAll(visible)) emptySet() else visible
    }
}
