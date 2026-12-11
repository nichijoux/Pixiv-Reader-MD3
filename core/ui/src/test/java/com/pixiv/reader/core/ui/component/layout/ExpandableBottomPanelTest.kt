package com.pixiv.reader.core.ui.component.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpandableBottomPanelTest {

    @Test
    fun `collapsed state anchors panel downward with compact scale and zero alpha`() {
        val transform = computeExpandablePanelTransform(
            spatialProgress = 0f,
            effectsProgress = 0f,
            dropOffsetPx = 56f,
        )
        assertEquals(0.26f, transform.scaleX, 0.0001f)
        assertEquals(0.34f, transform.scaleY, 0.0001f)
        assertEquals(56f, transform.translationY, 0.0001f)
        assertEquals(0f, transform.alpha, 0.0001f)
    }

    @Test
    fun `expanded resting state restores identity transform`() {
        val transform = computeExpandablePanelTransform(
            spatialProgress = 1f,
            effectsProgress = 1f,
            dropOffsetPx = 56f,
        )
        assertEquals(1f, transform.scaleX, 0.0001f)
        assertEquals(1f, transform.scaleY, 0.0001f)
        assertEquals(0f, transform.translationY, 0.0001f)
        assertEquals(1f, transform.alpha, 0.0001f)
    }

    @Test
    fun `spring overshoot preserves slight upward lift while clamping alpha`() {
        val transform = computeExpandablePanelTransform(
            spatialProgress = 1.03f,
            effectsProgress = 1.2f,
            dropOffsetPx = 50f,
        )
        assertTrue(transform.scaleX > 1f)
        assertTrue(transform.scaleY > 1f)
        assertTrue(transform.translationY < 0f)
        assertEquals(1f, transform.alpha, 0.0001f)
    }

    @Test
    fun `composition unmounts only when collapsed and both channels settled`() {
        assertTrue(shouldKeepExpandablePanelComposed(expanded = true, spatialProgress = 0f, effectsProgress = 0f))
        assertTrue(shouldKeepExpandablePanelComposed(expanded = false, spatialProgress = 0.08f, effectsProgress = 0f))
        assertTrue(shouldKeepExpandablePanelComposed(expanded = false, spatialProgress = 0f, effectsProgress = 0.04f))
        assertFalse(shouldKeepExpandablePanelComposed(expanded = false, spatialProgress = 0.001f, effectsProgress = 0.001f))
    }
}
