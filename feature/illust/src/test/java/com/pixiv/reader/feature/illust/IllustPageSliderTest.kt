package com.pixiv.reader.feature.illust

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IllustPageSliderTest {
    @Test
    fun `仅静态多图作品显示页码条`() {
        assertEquals(1..2, illustPageSliderRange(2, isAnimated = false))
        assertEquals(1..50, illustPageSliderRange(50, isAnimated = false))
        assertNull(illustPageSliderRange(0, isAnimated = false))
        assertNull(illustPageSliderRange(1, isAnimated = false))
        assertNull(illustPageSliderRange(50, isAnimated = true))
    }
}
