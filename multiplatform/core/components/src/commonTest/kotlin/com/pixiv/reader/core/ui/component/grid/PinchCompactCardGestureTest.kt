package com.pixiv.reader.core.ui.component.grid

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class PinchCompactCardGestureTest {
    @Test fun selectionOwnsTheGestureEvenIfTheHostAllowsPinch() {
        assertTrue(canPinchGrid(enabled = true, selecting = false))
        assertFalse(canPinchGrid(enabled = true, selecting = true))
        assertFalse(canPinchGrid(enabled = false, selecting = false))
    }

    @Test
    fun `完整信息态捏合达到阈值切换到纯图紧凑卡片`() {
        val tracker = PinchCompactGestureTracker()

        val first = tracker.onSample(currentSpan = 300f, zoomChange = 1f, currentCompact = false, minSpanDeltaPx = 48f)
        assertNull(first.toggledTo)
        assertEquals(1f, first.visualScale, 0.001f)

        val mid = tracker.onSample(currentSpan = 270f, zoomChange = 0.90f, currentCompact = false, minSpanDeltaPx = 48f)
        assertNull(mid.toggledTo)
        assertTrue(mid.visualScale < 1f)

        val trigger = tracker.onSample(currentSpan = 246f, zoomChange = 246f / 270f, currentCompact = false, minSpanDeltaPx = 48f)
        assertEquals(true, trigger.toggledTo)
        assertEquals(1f, trigger.visualScale, 0.001f)
        assertTrue(tracker.triggered)
    }

    @Test
    fun `纯图紧凑态展开达到阈值切换到完整信息卡片`() {
        val tracker = PinchCompactGestureTracker()

        tracker.onSample(currentSpan = 260f, zoomChange = 1f, currentCompact = true, minSpanDeltaPx = 48f)
        val mid = tracker.onSample(currentSpan = 286f, zoomChange = 1.10f, currentCompact = true, minSpanDeltaPx = 48f)
        assertNull(mid.toggledTo)
        assertTrue(mid.visualScale > 1f)

        val trigger = tracker.onSample(currentSpan = 315f, zoomChange = 315f / 286f, currentCompact = true, minSpanDeltaPx = 48f)
        assertEquals(false, trigger.toggledTo)
        assertEquals(1f, trigger.visualScale, 0.001f)
        assertTrue(tracker.triggered)
    }

    @Test
    fun `已在目标形态下同向手势不重复触发且阻力更轻`() {
        val tracker = PinchCompactGestureTracker()

        tracker.onSample(currentSpan = 300f, zoomChange = 1f, currentCompact = true, minSpanDeltaPx = 48f)
        val pinchAgain = tracker.onSample(currentSpan = 210f, zoomChange = 0.70f, currentCompact = true, minSpanDeltaPx = 48f)
        assertNull(pinchAgain.toggledTo)
        assertFalse(tracker.triggered)

        val effectiveScale = computePinchVisualScale(0.70f, currentCompact = false, triggered = false)
        assertTrue(pinchAgain.visualScale < 1f)
        assertTrue(pinchAgain.visualScale > effectiveScale)
    }

    @Test
    fun `双指初始距离过近且绝对位移不足时不误触发`() {
        val tracker = PinchCompactGestureTracker()

        tracker.onSample(currentSpan = 60f, zoomChange = 1f, currentCompact = false, minSpanDeltaPx = 48f)
        val jitter = tracker.onSample(currentSpan = 42f, zoomChange = 0.70f, currentCompact = false, minSpanDeltaPx = 48f)
        assertNull(jitter.toggledTo)
        assertFalse(tracker.triggered)
    }

    @Test
    fun `单次手势触发切换后反向移动不再二次触发`() {
        val tracker = PinchCompactGestureTracker()

        tracker.onSample(currentSpan = 300f, zoomChange = 1f, currentCompact = false, minSpanDeltaPx = 48f)
        val firstTrigger = tracker.onSample(currentSpan = 240f, zoomChange = 0.80f, currentCompact = false, minSpanDeltaPx = 48f)
        assertEquals(true, firstTrigger.toggledTo)

        val reverse = tracker.onSample(currentSpan = 390f, zoomChange = 390f / 240f, currentCompact = true, minSpanDeltaPx = 48f)
        assertNull(reverse.toggledTo)
        assertEquals(1f, reverse.visualScale, 0.001f)
    }

    @Test
    fun `非法缩放样本被安全忽略`() {
        val tracker = PinchCompactGestureTracker()

        val zeroSpan = tracker.onSample(currentSpan = 0f, zoomChange = 0.5f, currentCompact = false, minSpanDeltaPx = 48f)
        assertNull(zeroSpan.toggledTo)
        assertEquals(1f, zeroSpan.visualScale, 0.001f)

        val nanZoom = tracker.onSample(currentSpan = 300f, zoomChange = Float.NaN, currentCompact = false, minSpanDeltaPx = 48f)
        assertNull(nanZoom.toggledTo)
        assertEquals(1f, nanZoom.visualScale, 0.001f)
    }
}
