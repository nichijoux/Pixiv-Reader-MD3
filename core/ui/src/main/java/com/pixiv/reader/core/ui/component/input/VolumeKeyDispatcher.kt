package com.pixiv.reader.core.ui.component.input

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 硬件音量键分发栈：由 MainActivity.dispatchKeyEvent 驱动，
 * 让查看器等沉浸页在不依赖 Compose 焦点系统的前提下按 LIFO 顺序接管音量键。
 */
class VolumeKeyDispatcher {
    private val handlers = mutableListOf<(Int) -> Boolean>()

    fun register(handler: (Int) -> Boolean): () -> Unit {
        handlers.add(handler)
        return { handlers.remove(handler) }
    }

    fun dispatch(keyCode: Int): Boolean {
        for (i in handlers.lastIndex downTo 0) {
            if (handlers[i](keyCode)) return true
        }
        return false
    }
}

val LocalVolumeKeyDispatcher = staticCompositionLocalOf<VolumeKeyDispatcher?> { null }
val LocalVolumeKeyPagingEnabled = compositionLocalOf { false }
