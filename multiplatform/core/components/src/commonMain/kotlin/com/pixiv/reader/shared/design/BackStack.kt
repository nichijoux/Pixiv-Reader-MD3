package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf

/** 保留注册顺序。开关评论等子层时不会把父层挪到栈顶。 */
class BackStack {
    private val handlers = mutableListOf<() -> Boolean>()

    internal fun register(handler: () -> Boolean): () -> Unit {
        handlers += handler
        return { handlers.remove(handler) }
    }

    fun back(): Boolean = handlers.asReversed().toList().any { it() }
}

val LocalBackStack = staticCompositionLocalOf<BackStack?> { null }

@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)

@Composable
internal fun BackStack.RegisterBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val active by rememberUpdatedState(enabled)
    val action by rememberUpdatedState(onBack)
    DisposableEffect(this) {
        val dispose = register {
            if (!active) false else {
                action()
                true
            }
        }
        onDispose(dispose)
    }
}
