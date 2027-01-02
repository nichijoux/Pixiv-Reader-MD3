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
                player.play(true, { index -> decoded++; index }, FrameBudget(48L shl 20), {
                    width.toLong() * height * 4
                }) { shown.add(it) }
            }
            // 第 72 帧显示后已预读第 73 帧，离开页面时取消。
            advanceTimeBy(72 * 40L)
            job.cancelAndJoin()
            assertEquals(List(72) { it % 24 }, shown)
            assertEquals(24, decoded)
            val bytes = width.toLong() * height * 4 * decoded
            println("FRAMES round=$round width=$width shown=${shown.size} decoded=$decoded pixelBytes=$bytes " +
                "virtualMs=${testScheduler.currentTime - start}")
        }
    }

    @Test fun pauseDuringCachedLoopKeepsTheRemainderAndReleasesAllImages() = runTest {
        val budget = FrameBudget(2)
        val player = FramePlayback(2, { 40 }, testScheduler.timeSource)
        val decoded = mutableListOf<Int>()
        val shown = mutableListOf<Int>()
        fun start() = launch {
            player.play(true, { decoded += it; it }, budget, { 1L }) { shown += it }
        }
        val first = start()
        advanceTimeBy(115)
        first.cancelAndJoin()
        assertEquals(listOf(0, 1, 0), shown)
        assertEquals(listOf(0, 1), decoded)
        assertTrue(budget.reserve(2))
        budget.release(2)
        val second = start()
        advanceTimeBy(5)
        assertEquals(3, shown.size)
        runCurrent()
        assertEquals(listOf(0, 1, 0, 1), shown)
        second.cancelAndJoin()
        assertTrue(budget.reserve(2))
    }

    @Test fun partialBudgetSkipsOversizedFramesAndReturnsBytesOnExit() = runTest {
        val budget = FrameBudget(10)
        repeat(2) {
            val decoded = mutableListOf<Int>()
            val shown = mutableListOf<Int>()
            val player = FramePlayback(4, { 40 }, testScheduler.timeSource)
            val job = launch {
                player.play(true, { decoded += it; it }, budget, { listOf(6L, 11L, 5L, 4L)[it] }) { shown += it }
            }
            advanceTimeBy(320)
            job.cancelAndJoin()
            assertEquals(listOf(0, 1, 2, 3, 1, 2), decoded)
            assertEquals(List(8) { it % 4 }, shown)
        }
    }

    @Test fun sharedAndroidDetailBudgetAllowsOnlySixteenLargeFrames() = runTest {
        val budget = FrameBudget(32L shl 20)
        val frameBytes = 960L * 540 * 4
        val decoded = mutableListOf<Int>()
        val shown = mutableListOf<Int>()
        val job = launch {
            FramePlayback(24, { 40 }, testScheduler.timeSource).play(
                true, { decoded += it; it }, budget, { frameBytes },
            ) { shown += it }
        }
        advanceTimeBy(72 * 40L)
        assertTrue(!budget.reserve(frameBytes))
        job.cancelAndJoin()
        assertEquals(List(72) { it % 24 }, shown)
        assertEquals((0..23).toList() + (16..23) + (16..23), decoded)
        assertTrue(budget.reserve(32L shl 20))
    }

    @Test fun variableDelaysLoopAndResumeAtTheRemainingTime() = runTest {
        val times = listOf(70, 120, 30)
        val player = FramePlayback(times.size, times::get, testScheduler.timeSource)
        val budget = FrameBudget(3)
        val shown = mutableListOf<Int>()
        fun start() = launch { player.play(true, { it }, budget, { 1L }) { shown.add(it) } }
        val first = start()
        advanceTimeBy(100)
        first.cancelAndJoin()
        assertEquals(listOf(0, 1), shown)
        assertTrue(budget.reserve(3))
        budget.release(3)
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
