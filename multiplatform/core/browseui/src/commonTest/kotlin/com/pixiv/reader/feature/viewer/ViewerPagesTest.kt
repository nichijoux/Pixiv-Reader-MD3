package com.pixiv.reader.feature.viewer

import kotlin.test.Test
import kotlin.test.assertEquals

class ViewerPagesTest {
    @Test
    fun onlyTheOuterTwentyEightPercentTurnsPages() {
        assertEquals(-1, viewerTapDirection(27f, 100, true))
        assertEquals(0, viewerTapDirection(28f, 100, true))
        assertEquals(0, viewerTapDirection(72f, 100, true))
        assertEquals(1, viewerTapDirection(73f, 100, true))
    }

    @Test
    fun zoomAndUnknownSizeLeaveTapsToTheToolbar() {
        assertEquals(0, viewerTapDirection(0f, 100, false))
        assertEquals(0, viewerTapDirection(100f, 100, false))
        assertEquals(0, viewerTapDirection(1f, 0, true))
    }
}
