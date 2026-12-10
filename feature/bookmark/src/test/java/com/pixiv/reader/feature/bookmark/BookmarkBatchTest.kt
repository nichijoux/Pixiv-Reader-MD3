package com.pixiv.reader.feature.bookmark

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class BookmarkBatchTest {
    @Test
    fun `批量取消只传 false 并统计部分成功`() = runTest {
        val calls = mutableListOf<Pair<Long, Boolean>>()
        val succeeded = unbookmarkIllusts(linkedSetOf(1L, 2L, 3L)) { id, target ->
            calls += id to target
            if (id == 2L) Result.failure(IllegalStateException("failed")) else Result.success(Unit)
        }

        assertEquals(listOf(1L to false, 2L to false, 3L to false), calls)
        assertEquals(2, succeeded)
    }

    @Test
    fun `全部失败返回零且空选择不调用动作`() = runTest {
        assertEquals(0, unbookmarkIllusts(setOf(1L, 2L)) { _, _ ->
            Result.failure(IllegalStateException("failed"))
        })
        assertEquals(0, unbookmarkIllusts(emptySet()) { _, _ -> error("unexpected call") })
    }

    @Test
    fun `协程取消立即中止后续批量动作`() = runTest {
        val calls = mutableListOf<Long>()
        val cancellation = CancellationException("cancelled")
        try {
            unbookmarkIllusts(linkedSetOf(1L, 2L)) { id, _ ->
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
        val succeeded = editBookmarksBatch(linkedSetOf(10L, 20L, 30L)) { id ->
            calls += id
            if (id == 20L) throw IllegalStateException("network error")
        }

        assertEquals(listOf(10L, 20L, 30L), calls)
        assertEquals(2, succeeded)
    }

    @Test
    fun `批量编辑遇到协程取消立即传播`() = runTest {
        val calls = mutableListOf<Long>()
        val cancellation = CancellationException("cancelled")
        try {
            editBookmarksBatch(linkedSetOf(10L, 20L)) { id ->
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
