package com.pixiv.reader.core.common.parse

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 只记住上一个解析结果，等价网址不重复打扰，原始剪贴板内容不跨页面保存。
class ClipboardLinks(initial: PixivLink? = null) {
    var last = initial
        private set

    suspend fun prompt(
        enabled: () -> Boolean,
        read: suspend () -> PixivLink?,
        onTarget: (PixivLink) -> Boolean,
    ): PixivLink? {
        if (!enabled()) return null
        val next = read() ?: return null
        currentCoroutineContext().ensureActive()
        if (!enabled() || last == next) return null
        last = next
        return next.takeUnless(onTarget)
    }

    fun canOpen(link: PixivLink, enabled: Boolean, onTarget: Boolean): Boolean =
        enabled && last == link && !onTarget
}
