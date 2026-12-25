package com.pixiv.reader.core.interaction

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class SelectionBatchTest {
    @Test fun retriesOnlyFailuresInOrderAndNeverChangesExistingVisibility() = runTest {
        val calls = mutableListOf<Int>()
        val alreadyPrivate = mutableSetOf(1)
        fun batch(ids: Collection<Int>) = SelectionBatch(ids, BatchOperation.ADD) { InteractionVersion(1, 0) }
        val first = batch(listOf(1, 2, 2, 3, 4, 5)).run(alreadyPrivate::contains) { id, add ->
            assertEquals(true, add)
            calls += id
            if (id % 2 == 0) error("offline")
            alreadyPrivate += id
        }
        assertEquals(listOf(2, 3, 4, 5), calls)
        assertEquals(setOf(1), first.skipped)
        assertEquals(setOf(3, 5), first.succeeded)
        assertEquals(setOf(2, 4), first.failed)
        val second = batch(first.failed).run(alreadyPrivate::contains) { id, _ -> calls += id }
        assertEquals(setOf(2, 4), second.succeeded)
        assertEquals(listOf(2, 3, 4, 5, 2, 4), calls)
    }

    @Test fun connectionOrAccountChangeStopsWithoutPublishingOrReplaying() = runTest {
        var version = InteractionVersion(1, 1)
        val calls = mutableListOf<Int>()
        val batch = SelectionBatch(listOf(1, 2), BatchOperation.EDIT) { version }
        assertFailsWith<CancellationException> {
            batch.run({ true }, { _, _, _, _ -> error("stale progress") }) { id, _ ->
                calls += id
                version = InteractionVersion(2, 2)
            }
        }
        assertEquals(listOf(1), calls)
    }
}
