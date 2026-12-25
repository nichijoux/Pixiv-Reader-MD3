package com.pixiv.reader.feature.bookmark

import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.InteractionVersion
import com.pixiv.reader.core.interaction.SelectionBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class BookmarkBatchTest {
    private fun batch(ids: Set<Long>, operation: BatchOperation) =
        SelectionBatch(ids, operation) { InteractionVersion(1, 1) }

    @Test
    fun `批量取消只传 false 并统计部分成功`() = runTest {
        val calls = mutableListOf<Pair<Long, Boolean>>()
        val result = batch(linkedSetOf(1L, 2L, 3L), BatchOperation.REMOVE).run({ true }) { id, target ->
            calls += id to requireNotNull(target)
            if (id == 2L) Result.failure<Unit>(IllegalStateException("failed")).getOrThrow()
        }

        assertEquals(listOf(1L to false, 2L to false, 3L to false), calls)
        assertEquals(2, result.succeeded.size)
        assertEquals(setOf(2L), result.failed)
    }

    @Test
    fun `全部失败返回零且空选择不调用动作`() = runTest {
        val failed = batch(setOf(1L, 2L), BatchOperation.REMOVE).run({ true }) { _, _ ->
            Result.failure<Unit>(IllegalStateException("failed")).getOrThrow()
        }
        assertEquals(0, failed.succeeded.size)
        assertEquals(setOf(1L, 2L), failed.failed)
        val empty = batch(emptySet(), BatchOperation.REMOVE).run({ true }) { _, _ -> error("unexpected call") }
        assertEquals(0, empty.succeeded.size)
    }

    @Test
    fun `协程取消立即中止后续批量动作`() = runTest {
        val calls = mutableListOf<Long>()
        val cancellation = CancellationException("cancelled")
        try {
            batch(linkedSetOf(1L, 2L), BatchOperation.REMOVE).run({ true }) { id, _ ->
                calls += id
                throw cancellation
            }
            fail("应传播取消")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
        assertEquals(listOf(1L), calls)
    }

    @Test
    fun `批量编辑容忍单项失败并统计成功数`() = runTest {
        val calls = mutableListOf<Long>()
        val result = batch(linkedSetOf(10L, 20L, 30L), BatchOperation.EDIT).run({ true }) { id, target ->
            assertEquals(true, target)
            calls += id
            if (id == 20L) throw IllegalStateException("network error")
        }

        assertEquals(listOf(10L, 20L, 30L), calls)
        assertEquals(2, result.succeeded.size)
        assertEquals(setOf(20L), result.failed)
    }

    @Test
    fun `批量编辑遇到协程取消立即传播`() = runTest {
        val calls = mutableListOf<Long>()
        val cancellation = CancellationException("cancelled")
        try {
            batch(linkedSetOf(10L, 20L), BatchOperation.EDIT).run({ true }) { id, _ ->
                calls += id
                throw cancellation
            }
            fail("应传播取消")
        } catch (e: CancellationException) {
            assertSame(cancellation, e)
        }
        assertEquals(listOf(10L), calls)
    }
}
