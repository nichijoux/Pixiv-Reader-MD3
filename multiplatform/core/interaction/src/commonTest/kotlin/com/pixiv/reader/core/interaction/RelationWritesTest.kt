package com.pixiv.reader.core.interaction

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

class RelationWritesTest {
    @Test fun duplicateSharesFailureButOppositeIntentWaitsAndUsesCommittedValue() = runTest {
        val writes = RelationWrites<Long> { InteractionVersion(1, 1) }
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<Boolean>()
        var saved = false
        fun submit(enabled: Boolean) = async(start = CoroutineStart.UNDISPATCHED) {
            writes.submit(7, RelationChange(enabled), { saved }, { state, _ -> saved = state }) {
                calls += enabled
                gate.await()
                error("failed")
            }
        }
        val first = submit(true)
        val duplicate = submit(true)
        val reverse = submit(false)
        assertTrue(saved)
        assertEquals(listOf(true), calls)
        gate.complete(Unit)
        for (result in listOf(first, duplicate, reverse)) assertTrue(result.await().isFailure)
        assertEquals(listOf(true, false), calls)
        assertFalse(saved)
        assertFalse(writes.busy(7))
    }

    @Test fun lateConfirmationOnAnotherConnectionRollsBackWithoutReplay() = runTest {
        var version = InteractionVersion(2, 1)
        val writes = RelationWrites<Long> { version }
        var saved = false
        var calls = 0
        val job = async {
            writes.submit(8, RelationChange(true), { saved }, { value, _ -> saved = value }) {
                calls++
                version = version.copy(connection = 3)
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, calls)
        assertFalse(saved)
        assertFalse(writes.busy(8))
    }
}
