package com.pixiv.reader.core.comment.state

import com.pixiv.api.model.Comment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommentRepliesTest {
    @Test
    fun `持续失败只自动请求一次且重复组合不能启动重试循环`() = runTest {
        val replies = CommentReplies<Comment>(this)
        var calls = 0
        val fetch: suspend () -> List<Comment> = { calls++; error("failed") }
        replies.load(1L, fetch)
        runCurrent()
        repeat(5) { replies.load(1L, fetch) }
        runCurrent()

        assertEquals(1, calls)
        assertEquals(setOf(1L), replies.failed.value)
        assertTrue(replies.loading.value.isEmpty())
    }

    @Test
    fun `明确重试仅增加一次请求且成功空结果也会缓存`() = runTest {
        val replies = CommentReplies<Comment>(this)
        var calls = 0
        replies.load(1L) { calls++; error("failed") }
        runCurrent()
        replies.invalidate(1L)
        val fetch: suspend () -> List<Comment> = { calls++; emptyList() }
        replies.load(1L, fetch)
        replies.load(1L, fetch)
        runCurrent()
        replies.load(1L, fetch)
        runCurrent()

        assertEquals(2, calls)
        assertTrue(replies.items.value.containsKey(1L))
        assertEquals(emptyList<Comment>(), replies.items.value[1L])
        assertTrue(replies.failed.value.isEmpty())
    }

    @Test
    fun `同一父评论在途去重但其他父评论可以加载`() = runTest {
        val replies = CommentReplies<Comment>(this)
        val pending = CompletableDeferred<List<Comment>>()
        var calls = 0
        replies.load(1L) { calls++; pending.await() }
        replies.load(1L) { error("duplicate request") }
        replies.load(2L) { calls++; listOf(Comment(id = 20L)) }
        runCurrent()
        assertEquals(2, calls)
        assertEquals(setOf(1L), replies.loading.value)
        assertEquals(listOf(Comment(id = 20L)), replies.items.value[2L])

        pending.complete(listOf(Comment(id = 10L)))
        runCurrent()
        assertEquals(listOf(Comment(id = 10L)), replies.items.value[1L])
        assertTrue(replies.loading.value.isEmpty())
    }

    @Test
    fun `切换作品后旧失败不能污染新状态或清除新请求 loading`() = runTest {
        val replies = CommentReplies<Comment>(this)
        val old = CompletableDeferred<List<Comment>>()
        val fresh = CompletableDeferred<List<Comment>>()
        replies.load(1L) { old.await() }
        runCurrent()
        replies.clear()
        replies.load(1L) { fresh.await() }
        runCurrent()
        old.completeExceptionally(IllegalStateException("old failure"))
        runCurrent()

        assertTrue(replies.failed.value.isEmpty())
        assertTrue(1L in replies.loading.value)
        fresh.complete(listOf(Comment(id = 99L)))
        runCurrent()
        assertEquals(listOf(Comment(id = 99L)), replies.items.value[1L])
        assertTrue(replies.loading.value.isEmpty())
    }

    @Test
    fun `重载同一父评论时旧成功结果不能回填或清除新 loading`() = runTest {
        val replies = CommentReplies<Comment>(this)
        val old = CompletableDeferred<List<Comment>>()
        val fresh = CompletableDeferred<List<Comment>>()
        replies.load(1L) { old.await() }
        runCurrent()
        replies.invalidate(1L)
        replies.load(1L) { fresh.await() }
        runCurrent()
        old.complete(listOf(Comment(id = 10L)))
        runCurrent()

        assertFalse(replies.items.value.containsKey(1L))
        assertTrue(1L in replies.loading.value)
        fresh.complete(listOf(Comment(id = 99L)))
        runCurrent()
        assertEquals(listOf(Comment(id = 99L)), replies.items.value[1L])
    }

    @Test
    fun `取消请求释放 loading 且不留下失败状态`() = runTest {
        val replies = CommentReplies<Comment>(this)
        replies.load(1L) { throw CancellationException("cancelled") }
        runCurrent()
        assertTrue(replies.loading.value.isEmpty())
        assertTrue(replies.failed.value.isEmpty())
        replies.load(1L) { listOf(Comment(id = 10L)) }
        runCurrent()
        assertEquals(listOf(Comment(id = 10L)), replies.items.value[1L])
    }
}
