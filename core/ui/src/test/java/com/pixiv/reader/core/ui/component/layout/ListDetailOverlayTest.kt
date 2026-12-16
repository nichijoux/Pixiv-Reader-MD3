package com.pixiv.reader.core.ui.component.layout

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListDetailOverlayTest {
    @Test fun expandedRailLeavesNoRoomForDetailOn840DpWindow() {
        assertEquals(280f, detailPaneWidth(840f - 96f))
        assertNull(detailPaneWidth(840f - 220f))
    }

    @Test fun respectsListMinimumAfterOtherColumnsAreMeasured() {
        assertNull(detailPaneWidth(703f))
        assertEquals(280f, detailPaneWidth(704f))
        assertNull(detailPaneWidth(543f, minListWidth = 240f))
        assertEquals(280f, detailPaneWidth(544f, minListWidth = 240f))
    }

    @Test fun selectionSurvivesMultipleResizesAndDoesNotReturnAfterClose() {
        val widths = listOf(744, 703, 704, 620, 360, 744)
        for (width in widths) {
            val open = ListDetailLayout(width.dp, selected = 42L)
            val closed = ListDetailLayout(width.dp, selected = null)
            assertTrue(open.showDetail)
            assertEquals(width >= 704, open.showList)
            assertEquals(if (width >= 704) 280.dp else width.dp, open.detailWidth)
            assertFalse(closed.showDetail)
            assertTrue(closed.showList)
            assertEquals(width >= 704, closed.paneEnabled)
            assertEquals(open.listWidth, closed.listWidth)
            assertEquals(open.listWidth, detailListWidth(width.dp))
        }
    }

    @Test fun followUsesRemainingWidthAndSmallerListMinimum() {
        val narrow = ListDetailLayout(543.dp, selected = 42L, minListWidth = 240.dp)
        assertTrue(narrow.showDetail)
        assertFalse(narrow.showList)
        assertEquals(543.dp, narrow.detailWidth)
        val split = ListDetailLayout(544.dp, selected = 42L, minListWidth = 240.dp)
        assertTrue(split.showList && split.showDetail)
        assertEquals(240.dp, split.listWidth)
        assertEquals(280.dp, split.detailWidth)
    }

    @Test fun previewUsesRealListWidthIncludingPaneGapAndWidthLimits() {
        assertEquals(620.dp, detailListWidth(620.dp))
        assertEquals(400.dp, detailListWidth(704.dp))
        assertEquals(440.dp, detailListWidth(744.dp))
        assertEquals(768.dp, detailListWidth(1200.dp))
        assertEquals(1516.dp, detailListWidth(2000.dp))
        assertEquals(760.dp, detailListWidth(800.dp, minListWidth = 600.dp))
    }
}
