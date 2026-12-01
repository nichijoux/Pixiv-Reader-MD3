package com.pixiv.reader.core.ui.component.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedPullUpGateStateTest {

    private fun newGate() = RelatedPullUpGateState(
        thresholdPx = 100f,
        maxPullPx = 150f,
        minDragForFlingPx = 30f,
        flingVelocityThresholdPx = 500f,
    )

    @Test
    fun `单次从上方滚到底部不会直接蓄力或解锁`() {
        val gate = newGate()
        gate.onListScrolledForward()
        val consumed = gate.onOverscrollUp(availableY = -120f, atBottom = true)
        assertEquals(0f, consumed, 0.001f)
        assertEquals(0f, gate.pullPx, 0.001f)
        assertFalse(gate.onRelease(flingVelocityY = -800f))
        assertFalse(gate.scrolledDuringCurrentDrag)
    }

    @Test
    fun `落底松手后再次上滑达到阈值即可解锁`() {
        val gate = newGate()
        gate.onListScrolledForward()
        assertFalse(gate.onRelease(0f))

        // 第二次额外上滑
        assertEquals(-60f, gate.onOverscrollUp(-60f, atBottom = true), 0.001f)
        assertEquals(0.6f, gate.progress, 0.001f)
        assertFalse(gate.isReady)

        assertEquals(-50f, gate.onOverscrollUp(-50f, atBottom = true), 0.001f)
        assertEquals(1f, gate.progress, 0.001f)
        assertTrue(gate.isReady)

        assertTrue(gate.onRelease(0f))
        assertEquals(0f, gate.pullPx, 0.001f)
    }

    @Test
    fun `蓄力中途向下回拉可平滑取消而不解锁`() {
        val gate = newGate()
        gate.onOverscrollUp(-80f, atBottom = true)
        assertEquals(80f, gate.pullPx, 0.001f)

        val pulledBack = gate.onPullBack(50f)
        assertEquals(50f, pulledBack, 0.001f)
        assertEquals(30f, gate.pullPx, 0.001f)
        assertFalse(gate.onRelease(0f))
    }

    @Test
    fun `触底后小幅快拂也可响应解锁`() {
        val gate = newGate()
        gate.onOverscrollUp(-35f, atBottom = true)
        assertFalse(gate.isReady)
        assertTrue(gate.onRelease(flingVelocityY = -600f))
    }

    @Test
    fun `未触底时的向上拖拽不触发蓄力`() {
        val gate = newGate()
        assertEquals(0f, gate.onOverscrollUp(-120f, atBottom = false), 0.001f)
        assertEquals(0f, gate.pullPx, 0.001f)
    }
}
