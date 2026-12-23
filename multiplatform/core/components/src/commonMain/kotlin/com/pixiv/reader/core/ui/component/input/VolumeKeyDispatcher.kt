package com.pixiv.reader.core.ui.component.input

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 硬件音量键分发栈：由 MainActivity.dispatchKeyEvent 驱动，
 * 让查看器等沉浸页在不依赖 Compose 焦点系统的前提下按 LIFO 顺序接管音量键。
 */
class VolumeKeyDispatcher {
    private val handlers = mutableListOf<(Boolean) -> Unit>()

    fun register(handler: (Boolean) -> Unit): () -> Unit {
        handlers.add(handler)
        return { handlers.remove(handler) }
    }

    fun dispatch(forward: Boolean): Boolean {
        val handler = handlers.lastOrNull() ?: return false
        handler(forward)
        return true
    }
}

val LocalVolumeKeyDispatcher = staticCompositionLocalOf<VolumeKeyDispatcher?> { null }
val LocalVolumeKeyPagingEnabled = compositionLocalOf { false }

/** 只注册当前可翻页的界面。翻页后更新回调，不改变已有的接管顺序。 */
@Composable
fun VolumeKeyPaging(enabled: Boolean, onTurn: (forward: Boolean) -> Unit) {
    val dispatcher = LocalVolumeKeyDispatcher.current ?: return
    if (!enabled) return
    val turn by rememberUpdatedState(onTurn)
    DisposableEffect(dispatcher) {
        val unregister = dispatcher.register { turn(it) }
        onDispose { unregister() }
    }
}
