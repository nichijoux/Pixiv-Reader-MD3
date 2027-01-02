package com.pixiv.reader.core.interaction

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

class SelectionBatchTest {
    @Test fun cancellationBeforeDispatchReleasesTheBatchForRetry() = runTest {
        val batch = WorkBatch(this) { InteractionVersion(1, 0) }
        val calls = mutableListOf<Long>()
        fun submit() = batch.start(
            setOf(42L), BatchOperation.REMOVE, BookmarkDraft(false), known = { true },
            apply = { id, _, _ -> calls += id }, onRemaining = {}, onResult = {},
        )
        submit()
        batch.cancel()
        yield()
        assertNull(batch.progress.value)
        assertEquals(emptyList(), calls)
        submit()
        yield()
        assertEquals(listOf(42L), calls)
        assertNull(batch.progress.value)
    }

    @Test fun cancellationAtTheEndOfAWriteDoesNotQueueThatItemAgain() = runTest {
        val batch = WorkBatch(this) { InteractionVersion(1, 0) }
        var left = emptySet<Long>()
        val calls = mutableListOf<Long>()
        batch.start(
            linkedSetOf(1L, 2L, 3L, 4L), BatchOperation.ADD, BookmarkDraft(false), known = { it == 1L },
            apply = { id, _, _ ->
                calls += id
                if (id == 2L) error("offline")
                batch.cancel()
            },
            onRemaining = { left = it },
            onResult = { error("cancelled") },
        )
        yield()
        assertEquals(listOf(2L, 3L), calls)
        assertEquals(setOf(2L, 4L), left)
        assertNull(batch.progress.value)
    }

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
