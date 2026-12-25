package com.pixiv.reader.core.common.media

import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class FramePlayback(
    private val count: Int,
    private val duration: (Int) -> Int,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private val player = Mutex()
    private var index = -1
    private var remaining = 0L

    // 生命周期暂停和用户暂停都取消本轮预读，只保留正在显示的帧及其剩余时长。
    suspend fun <T : Any> play(playing: Boolean, decode: suspend (Int) -> T?, show: (T) -> Unit) = player.withLock {
        coroutineScope {
            if (count <= 0) return@coroutineScope
            if (index < 0) {
                val first = decode(0) ?: return@coroutineScope
                ensureActive()
                show(first)
                index = 0
                remaining = frameDuration(duration(index)).toLong()
            }
            if (!playing || count == 1) return@coroutineScope
            while (true) {
                val next = (index + 1) % count
                val start = clock.markNow()
                val pending = async { decode(next) }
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
}
