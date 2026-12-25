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
