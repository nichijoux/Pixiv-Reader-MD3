package com.pixiv.reader.core.comment.state

import com.pixiv.api.model.Comment
import com.pixiv.api.model.CommentResponse
import com.pixiv.reader.core.network.paging.PagedState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommentReloadTest {
    @Test
    fun `发布后的强制刷新不被在途首屏忽略且旧结果不能隐藏新评论`() = runTest {
        val state = PagedState<Comment> { it.id }
        val old = CompletableDeferred<CommentResponse>()
        val oldJob = launch {
            state.reloadComments({ old.await() }, { error("unexpected next page") })
        }
        runCurrent()
        var refreshCalls = 0
        state.reloadComments(
            fetch = { refreshCalls++; response(2L, 1L) },
            fetchNext = { error("unexpected next page") },
        )
        old.complete(response(1L))
        oldJob.join()

        assertEquals(1, refreshCalls)
        assertEquals(listOf(2L, 1L), state.items.value.map { it.id })
        assertFalse(state.isLoading.value)
    }

    @Test
    fun `连续删除的最新刷新生效且旧首屏不会清除其 loading`() = runTest {
        val state = PagedState<Comment> { it.id }
        val first = CompletableDeferred<CommentResponse>()
        val second = CompletableDeferred<CommentResponse>()
        val latest = CompletableDeferred<CommentResponse>()
        var calls = 0
        val firstJob = launch {
            state.reloadComments({ calls++; first.await() }, { error("unexpected next page") })
        }
        runCurrent()
        val secondJob = launch {
            state.reloadComments({ calls++; second.await() }, { error("unexpected next page") })
        }
        runCurrent()
        val latestJob = launch {
            state.reloadComments({ calls++; latest.await() }, { error("unexpected next page") })
        }
        runCurrent()
        second.complete(response(2L))
        secondJob.join()
        first.complete(response(1L, 2L))
        firstJob.join()

        assertEquals(3, calls)
        assertTrue(state.isLoading.value)
        assertTrue(state.items.value.isEmpty())
        latest.complete(response())
        latestJob.join()
        assertTrue(state.items.value.isEmpty())
        assertFalse(state.isLoading.value)
    }

    @Test
    fun `写入刷新后旧续页失败不能污染错误和新游标`() = runTest {
        val state = PagedState<Comment> { it.id }
        val oldPage = CompletableDeferred<CommentResponse>()
        state.reloadComments(
            fetch = { response(1L).copy(next_url = "old") },
            fetchNext = { oldPage.await() },
        )
        val oldJob = launch { state.loadMore() }
        runCurrent()
        val cursors = mutableListOf<String>()
        state.reloadComments(
            fetch = { response(2L).copy(next_url = "new") },
            fetchNext = { cursor -> cursors += cursor; response(3L) },
        )
        oldPage.completeExceptionally(IllegalStateException("old failure"))
        oldJob.join()
        state.loadMore()

        assertEquals(listOf("new"), cursors)
        assertEquals(listOf(2L, 3L), state.items.value.map { it.id })
        assertNull(state.error.value)
    }

    private fun response(vararg ids: Long) = CommentResponse(comments = ids.map { Comment(id = it) })
}
