package com.pixiv.reader.core.common.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class FramePlaybackTest {
    @Test fun threeLoopsWithFixedPixelSizes() = runTest {
        for (round in 1..5) for ((width, height) in listOf(320 to 180, 960 to 540)) {
            val start = testScheduler.currentTime
            var decoded = 0
            val shown = mutableListOf<Int>()
            val player = FramePlayback(24, { 40 }, testScheduler.timeSource)
            val job = launch {
                player.play(true, { index -> decoded++; index }) { shown.add(it) }
            }
            // 第 72 帧显示后已预读第 73 帧，离开页面时取消。
            advanceTimeBy(72 * 40L)
            job.cancelAndJoin()
            assertEquals(List(72) { it % 24 }, shown)
            val bytes = width.toLong() * height * 4 * decoded
            println("FRAMES round=$round width=$width shown=${shown.size} decoded=$decoded pixelBytes=$bytes " +
                "virtualMs=${testScheduler.currentTime - start}")
        }
    }

    @Test fun variableDelaysLoopAndResumeAtTheRemainingTime() = runTest {
        val times = listOf(70, 120, 30)
        val player = FramePlayback(times.size, times::get, testScheduler.timeSource)
        val shown = mutableListOf<Int>()
        fun start() = launch { player.play(true, { it }) { shown.add(it) } }
        val first = start()
        advanceTimeBy(100)
        first.cancelAndJoin()
        assertEquals(listOf(0, 1), shown)
        player.play<Int>(false, { error("No decode while paused") }) { error("Already showing a frame") }
        advanceTimeBy(1_000)
        val next = start()
        advanceTimeBy(90)
        assertEquals(listOf(0, 1), shown)
        runCurrent()
        assertEquals(listOf(0, 1, 2), shown)
        advanceTimeBy(30)
        runCurrent()
        next.cancelAndJoin()
        assertEquals(listOf(0, 1, 2, 0), shown)
    }

    @Test fun noFramesSingleFrameAndInitialPauseDoNotSpin() = runTest {
        val seen = mutableListOf<Int>()
        for (count in 0..2) {
            FramePlayback(count, { 40 }).play(count < 2, { it }) { seen.add(count) }
        }
        assertEquals(listOf(1, 2), seen)
    }

    @Test fun leavingCancelsUnfinishedDecodeWithoutDisplayingIt() = runTest {
        var released = false
        val player = FramePlayback(2, { 120 })
        val seen = mutableListOf<Int>()
        val run = launch {
            player.play(true, {
                if (it == 0) "first" else try { awaitCancellation() } finally { released = true }
            }) { seen.add(it.length) }
        }
        runCurrent()
        run.cancelAndJoin()
        assertEquals(listOf(5), seen)
        assertTrue(released)
    }
}
