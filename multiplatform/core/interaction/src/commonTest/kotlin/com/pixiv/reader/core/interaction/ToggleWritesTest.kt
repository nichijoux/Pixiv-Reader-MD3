package com.pixiv.reader.core.interaction

import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.model.visibleWatches
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

class ToggleWritesTest {
    @Test fun renewedUndoRetainsTheNewestEntryAndOnlyEvictsTheOldest() {
        val history = UndoHistory<Int> { InteractionVersion(1, 2) }
        val issued = List(64, history::issue)
        val renewed = history.issue(0)
        val recent = history.issue(64)
        assertFalse(issued[0]())
        assertFalse(issued[1]())
        assertTrue(issued.drop(2).all { it() })
        assertTrue(renewed())
        assertFalse(renewed())
        assertTrue(recent())
    }

    @Test fun pendingOverrideSurvivesLateLoadAndFailureRestoresPrevious() = runTest {
        val changes = ToggleWrites<Long>({ InteractionVersion(4, 1) })
        val gate = CompletableDeferred<Unit>()
        val job = async(start = CoroutineStart.UNDISPATCHED) {
            changes.change(7, false) { gate.await(); error("offline") }
        }
        assertEquals(ToggleUiState.TURNING_OFF, changes.initial(7, true))
        gate.complete(Unit)
        assertTrue(job.await().isFailure)
        assertEquals(ToggleUiState.ON, changes.states.value[7])
    }

    @Test fun watchRowsRespectTypeAndOrderAndRejectUndoAfterAnotherEditOrRefresh() = runTest {
        val books = ToggleWrites<Long>({ InteractionVersion(4, 1) })
        val comics = ToggleWrites<Long>({ InteractionVersion(4, 1) })
        val rows = listOf(11L, 12L, 13L)
        suspend fun remove() = comics.change(12, false) {}.getOrThrow()
        remove()
        val first = comics.undoRemoval(12)
        assertEquals(rows, rows.visibleWatches(books.states.value) { it })
        assertEquals(listOf(11L, 13L), rows.visibleWatches(comics.states.value) { it })
        assertTrue(first())
        assertFalse(first())
        comics.change(12, true) {}.getOrThrow()
        assertEquals(rows, rows.visibleWatches(comics.states.value) { it })
        remove()
        val stale = comics.undoRemoval(12)
        comics.initial(12, enabled = true, refresh = true)
        assertFalse(stale())
        remove()
        val refreshed = comics.undoRemoval(12)
        comics.undo.clear()
        assertFalse(refreshed())
    }

    @Test fun undoIsSingleUseAndBoundToActionRefreshAndSession() = runTest {
        var version = InteractionVersion(1, 1)
        val changes = ToggleWrites<Long>({ version })
        val once = changes.undo.issue(1)
        assertTrue(once())
        assertFalse(once())
        val stale = changes.undo.issue(1)
        val other = changes.undo.issue(2)
        changes.change(1, true) {}
        changes.change(1, false) {}
        assertFalse(stale())
        assertTrue(other())
        val refreshed = changes.undo.issue(1)
        changes.undo.clear()
        assertFalse(refreshed())
        val switched = changes.undo.issue(1)
        version = InteractionVersion(2, 1)
        assertFalse(switched())
    }
}
