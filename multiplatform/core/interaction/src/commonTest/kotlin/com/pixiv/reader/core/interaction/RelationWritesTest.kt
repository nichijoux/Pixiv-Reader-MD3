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

    @Test fun oldFailureAndItsDuplicateCannotNotifyAfterSwitchOrReleaseTheNewWrite() = runTest {
        var owner = InteractionVersion(1, 1)
        val writes = RelationWrites<Long> { owner }
        val old = CompletableDeferred<Unit>()
        val fresh = CompletableDeferred<Unit>()
        val calls = mutableListOf<Long>()
        var saved = false
        var errors = 0
        fun submit() = async(start = CoroutineStart.UNDISPATCHED) {
            writes.submit(7, RelationChange(true), { saved }, { value, _ -> saved = value }) {
                calls += owner.generation
                if (owner.generation == 1L) {
                    old.await()
                    error("offline")
                }
                fresh.await()
            }.onFailure { errors++ }
        }
        val first = submit()
        val duplicate = submit()
        owner = InteractionVersion(2, 2)
        writes.clear()
        saved = false
        val next = submit()
        old.complete(Unit)
        first.join()
        duplicate.join()
        assertEquals(0, errors)
        assertTrue(first.isCancelled && duplicate.isCancelled)
        assertTrue(writes.busy(7))
        assertTrue(saved)
        fresh.complete(Unit)
        assertTrue(next.await().isSuccess)
        assertFalse(writes.busy(7))
        assertEquals(listOf(1L, 2L), calls)
    }

    @Test fun failedRequestOnReplacedConnectionRollsBackSilently() = runTest {
        var version = InteractionVersion(1, 1)
        val writes = RelationWrites<Long> { version }
        var saved = false
        val job = async {
            writes.submit(7, RelationChange(true), { saved }, { value, _ -> saved = value }) {
                version = version.copy(connection = 2)
                error("connection closed")
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(saved)
        assertFalse(writes.busy(7))
    }

    @Test fun duplicateResumingAfterAccountChangeCannotReportTheOldSuccess() = runTest {
        var version = InteractionVersion(1, 1)
        val writes = RelationWrites<Long> { version }
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        suspend fun submit() = writes.submit(1, RelationChange(true), { false }, { _, _ -> }) {
            calls++
            gate.await()
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            assertTrue(submit().isSuccess)
            version = InteractionVersion(2, 2)
        }
        val duplicate = async(start = CoroutineStart.UNDISPATCHED) { submit() }
        gate.complete(Unit)
        first.await()
        duplicate.join()
        assertTrue(duplicate.isCancelled)
        assertEquals(1, calls)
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
