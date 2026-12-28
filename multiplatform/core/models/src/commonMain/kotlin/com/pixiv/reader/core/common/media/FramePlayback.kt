package com.pixiv.reader.core.common.media

import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FrameBudget(private val limit: Long) {
    private val used = MutableStateFlow(0L)

    internal fun reserve(bytes: Long): Boolean {
        while (true) {
            val current = used.value
            if (bytes <= 0 || bytes > limit - current) return false
            if (used.compareAndSet(current, current + bytes)) return true
        }
    }

    internal fun release(bytes: Long) = used.update { it - bytes }
}

class FramePlayback(
    private val count: Int,
    private val duration: (Int) -> Int,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private val player = Mutex()
    private var index = -1
    private var remaining = 0L

    // 生命周期暂停和用户暂停都取消本轮预读，只保留正在显示的帧及其剩余时长。
    suspend fun <T : Any> play(
        playing: Boolean,
        decode: suspend (Int) -> T?,
        budget: FrameBudget? = null,
        byteSize: (T) -> Long = { 0L },
        show: (T) -> Unit,
    ) = player.withLock {
        val cached = mutableMapOf<Int, T>()
        var retained = 0L
        suspend fun frame(index: Int): T? {
            cached[index]?.let { return it }
            val value = decode(index) ?: return null
            if (playing && count > 1 && budget != null) {
                // 顺序循环时固定保留装得下的帧，避免逐帧淘汰让下一圈全部未命中。
                val bytes = byteSize(value)
                if (budget.reserve(bytes)) {
                    retained += bytes
                    cached[index] = value
                }
            }
            return value
        }
        try {
            render(playing, ::frame, show)
        } finally {
            cached.clear()
            budget?.release(retained)
        }
    }

    private suspend fun <T : Any> render(playing: Boolean, frame: suspend (Int) -> T?, show: (T) -> Unit) =
        coroutineScope {
            if (count <= 0) return@coroutineScope
            if (index < 0) {
                val first = frame(0) ?: return@coroutineScope
                ensureActive()
                show(first)
                index = 0
                remaining = frameDuration(duration(index)).toLong()
            }
            if (!playing || count == 1) return@coroutineScope
            while (true) {
                val next = (index + 1) % count
                val start = clock.markNow()
                val pending = async { frame(next) }
                try {
                    delay(remaining)
                    val frame = pending.await() ?: return@coroutineScope
                    ensureActive()
                    show(frame)
                    index = next
                    remaining = frameDuration(duration(index)).toLong()
                } catch (cancelled: CancellationException) {
                    remaining = (remaining - start.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L)
                    throw cancelled
                }
            }
        }
}
