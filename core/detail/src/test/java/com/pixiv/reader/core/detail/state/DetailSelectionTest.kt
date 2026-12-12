package com.pixiv.reader.core.detail.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailSelectionTest {
    @Test
    fun returningToSameIdRejectsResultsFromBothPreviousSelections() {
        val selection = DetailSelection(11)
        val first = selection.currentCheck()
        assertTrue(selection.switchTo(22))
        val second = selection.currentCheck()
        assertTrue(selection.switchTo(11))
        assertFalse(first())
        assertFalse(second())
        assertTrue(selection.currentCheck()())
        assertEquals(11L, selection.id.value)
    }

    @Test
    fun emptyPaneAndRepeatedSelectionDoNotInvalidateCurrentWork() {
        val selection = DetailSelection(0)
        assertTrue(selection.switchTo(11))
        val current = selection.currentCheck()
        assertFalse(selection.switchTo(0))
        assertFalse(selection.switchTo(11))
        assertTrue(current())
    }
}
