package com.pixiv.reader.core.ui.component.layout

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkDetailStateTest {
    @Test fun compactUsesOriginalNavigationAndExpandedReplacesDetailWithoutNavigation() {
        val state = WorkDetailState()
        val destinations = mutableListOf<Long>()
        val compact = ListDetailLayout(390.dp, null)
        val expanded = ListDetailLayout(960.dp, null)
        state.open(7L, false, compact.paneEnabled) { destinations += it }
        state.open(8L, true, compact.paneEnabled) { destinations += it }
        assertNull(state.selected)

        state.open(7L, false, expanded.paneEnabled) { destinations += it }
        assertFalse(requireNotNull(state.selected).isNovel)
        state.open(7L, true, expanded.paneEnabled) { destinations += it }
        assertTrue(requireNotNull(state.selected).isNovel)
        assertFalse(state.matches(7L, isNovel = false))
        assertTrue(state.matches(7L, isNovel = true))
        state.open(9L, true, expanded.paneEnabled) { destinations += it }
        assertFalse(state.matches(7L, isNovel = true))
        assertEquals(9L, state.selected?.id)
        assertEquals(listOf(7L, 8L), destinations)
    }

    @Test fun reselectingTheOriginalCardResetsInPaneBrowsingButAppendingRowsDoesNot() {
        val state = WorkDetailState()
        state.open(12L, false, true) { error("unexpected navigation") }
        val first = requireNotNull(state.selected)
        state.closeIfMissing(setOf(12L, 13L))
        assertSame(first, state.selected)
        state.open(12L, false, true) { error("unexpected navigation") }
        assertNotSame(first, state.selected)
        assertEquals(first.id, state.selected?.id)
        state.closeIfMissing(setOf(13L))
        assertNull(state.selected)
    }

    @Test fun restoringASplitSelectionInANarrowWindowShowsOnlyDetailUntilClosed() {
        val state = WorkDetailState()
        state.open(87L, true, true) { error("unexpected navigation") }
        val restored = with(WorkDetailState.Saver) {
            val scope = SaverScope { true }
            requireNotNull(restore(requireNotNull(scope.save(state))))
        }
        assertEquals(87L, restored.selected?.id)
        assertTrue(requireNotNull(restored.selected).isNovel)
        val narrow = ListDetailLayout(490.dp, restored.selected)
        assertFalse(narrow.showList)
        assertTrue(narrow.showDetail)
        restored.close()
        assertTrue(ListDetailLayout(490.dp, restored.selected).showList)
    }

    @Test fun invalidOrIncompleteSavedSelectionNeverStartsADetailRequest() {
        val saver = WorkDetailState.Saver
        assertNull(saver.restore(emptyList<Any>()))
        assertNull(saver.restore(listOf(1L)))
        assertNull(saver.restore(listOf(-5L, true)))
        val state = WorkDetailState()
        state.open(0L, false, true) { error("unexpected navigation") }
        assertNull(state.selected)
    }
}
