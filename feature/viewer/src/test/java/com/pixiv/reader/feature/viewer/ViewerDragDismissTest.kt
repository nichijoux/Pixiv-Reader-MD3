package com.pixiv.reader.feature.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerDragDismissTest {

    @Test
    fun `computeDismissProgress clamps negative and overflow values`() {
        assertEquals(0f, computeDismissProgress(-40f, 200f), 0.0001f)
        assertEquals(0f, computeDismissProgress(0f, 200f), 0.0001f)
        assertEquals(0.5f, computeDismissProgress(100f, 200f), 0.0001f)
        assertEquals(1f, computeDismissProgress(320f, 200f), 0.0001f)
        assertEquals(0f, computeDismissProgress(100f, 0f), 0.0001f)
    }

    @Test
    fun `computeDismissScale and scrim alpha shrink smoothly within bounds`() {
        assertEquals(1f, computeDismissScale(0f), 0.0001f)
        assertEquals(0.84f, computeDismissScale(1f), 0.0001f)
        assertEquals(1f, computeDismissScrimAlpha(0f), 0.0001f)
        assertEquals(0.35f, computeDismissScrimAlpha(1f), 0.0001f)
    }

    @Test
    fun `shouldDismissOnRelease triggers on distance or fast downward fling`() {
        assertTrue(shouldDismissOnRelease(offsetY = 210f, velocityY = 0f, thresholdPx = 200f, velocityThresholdPx = 1000f))
        assertTrue(shouldDismissOnRelease(offsetY = 60f, velocityY = 1200f, thresholdPx = 200f, velocityThresholdPx = 1000f))
        assertFalse(shouldDismissOnRelease(offsetY = 20f, velocityY = 1200f, thresholdPx = 200f, velocityThresholdPx = 1000f))
        assertFalse(shouldDismissOnRelease(offsetY = 120f, velocityY = 400f, thresholdPx = 200f, velocityThresholdPx = 1000f))
        assertFalse(shouldDismissOnRelease(offsetY = 0f, velocityY = 1500f, thresholdPx = 200f, velocityThresholdPx = 1000f))
    }

    @Test
    fun `scrubberPageIndex maps fractions safely across edge page counts`() {
        assertEquals(0, scrubberPageIndex(0.5f, 0))
        assertEquals(0, scrubberPageIndex(0.5f, 1))
        assertEquals(0, scrubberPageIndex(-0.2f, 10))
        assertEquals(9, scrubberPageIndex(1.5f, 10))
        assertEquals(5, scrubberPageIndex(0.5f, 10))
        assertEquals(2, scrubberPageIndex(0.5f, 5))
    }
}
