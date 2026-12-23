package com.pixiv.reader.shared.design

import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.layout.ListDetailLayout
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayoutTest {
    @Test fun windowClassesAndNetWidths() {
        assertEquals(WindowSizeClass.Compact, classifyWindowWidth(599))
        assertEquals(WindowSizeClass.Medium, classifyWindowWidth(600))
        assertEquals(WindowSizeClass.Medium, classifyWindowWidth(839))
        assertEquals(WindowSizeClass.Expanded, classifyWindowWidth(840))
        val selected = Any()
        val single = ListDetailLayout(703.dp, selected)
        assertFalse(single.showList)
        assertTrue(single.showDetail)
        assertEquals(703.dp, single.detailWidth)
        val dual = ListDetailLayout(704.dp, selected)
        assertTrue(dual.showList && dual.showDetail)
        assertEquals(400.dp, dual.listWidth)
        assertEquals(280.dp, dual.detailWidth)
        assertEquals(460.dp, ListDetailLayout(2000.dp, selected).detailWidth)
        assertTrue(ListDetailLayout(544.dp, selected, 240.dp).paneEnabled)
        assertFalse(ListDetailLayout(543.dp, selected, 240.dp).paneEnabled)
        assertFalse(ListDetailLayout(704.dp, null).showDetail)
    }

    @Test fun innermostFirst() {
        val stack = BackStack()
        var seen = ""
        val remove = stack.register { seen += "A"; true }
        val pop = stack.register { seen += "B"; true }
        stack.register { false }
        assertTrue(stack.back())
        pop()
        assertTrue(stack.back())
        remove()
        assertFalse(stack.back())
        assertEquals("BA", seen)
    }
}
