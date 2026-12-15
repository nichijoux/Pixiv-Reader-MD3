package com.pixiv.reader.core.ui.component.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
