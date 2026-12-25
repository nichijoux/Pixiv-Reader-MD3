package com.pixiv.reader.feature.viewer

import com.pixiv.reader.core.ui.component.detail.browseWindow
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class ViewerPagesTest {
    @Test fun selectionCannotJumpIntoAnAdjacentWorkOrUseOfflineActions() {
        val page = ViewerSelection(23, 2, animated = false, offline = false, first = 8)
        assertTrue(page.multiple)
        assertTrue(page.remoteActions)
        assertEquals(8, page.page(0))
        assertEquals(9, page.page(1))
        assertNull(page.page(2))
        assertNull(page.page(-1))
        val local = ViewerSelection(23, 1, animated = false, offline = true)
        assertFalse(local.multiple)
        assertFalse(local.remoteActions)
        assertFalse(local.wallpaper(true))
        assertNull(local.page(1))
        assertFalse(ViewerSelection(23, 1, true, false).wallpaper(true))
    }

    @Test fun sessionsKeepVisibleItemsInOrderAroundTheClickedWork() {
        val works = listOf(0, 1, 2, 2, 3, 4, 5, 6)
        assertEquals(listOf(2, 4, 5, 6), works.browseWindow(6, 4) { it.takeUnless { n -> n == 3 } })
        assertEquals(emptyList(), works.browseWindow(3, 3) { it.takeUnless { n -> n == 3 } })
    }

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
