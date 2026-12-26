package com.pixiv.reader.feature.comic.state

import com.pixiv.api.model.ComicWork
import com.pixiv.reader.core.ui.state.PagedState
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
class ComicSearchPagingTest {
    @Test
    fun `旧搜索续页迟到不会跳过新搜索第二页或复位其加载状态`() = runTest {
        val state = PagedState<ComicWork> { it.id }
        val oldPage = CompletableDeferred<List<ComicWork>>()
        val newPage = CompletableDeferred<List<ComicWork>>()
        val calls = mutableListOf<Pair<String, Int>>()
        val fetch: suspend (String, Int) -> List<ComicWork> = { keyword, page ->
            calls += keyword to page
            when (keyword to page) {
                "A" to 2 -> oldPage.await()
                "B" to 2 -> newPage.await()
                "A" to 1 -> works(100L)
                "B" to 1 -> works(1_000L)
                else -> error("unexpected page: $keyword/$page")
            }
        }
        state.controller.loadComicSearch("A", fetch)
        val oldJob = launch { state.loadMore() }
        runCurrent()
        state.controller.loadComicSearch("B", fetch)
        val newJob = launch { state.loadMore() }
        runCurrent()

        oldPage.complete(works(200L))
        oldJob.join()
        assertTrue(state.isLoadingMore.value)
        assertEquals(works(1_000L), state.items.value)

        newPage.complete(listOf(ComicWork(id = 2_000L)))
        newJob.join()
        assertEquals(listOf("A" to 1, "A" to 2, "B" to 1, "B" to 2), calls)
        assertEquals(works(1_000L) + ComicWork(id = 2_000L), state.items.value)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `续页失败重试仍请求同一页并清除错误`() = runTest {
        val state = PagedState<ComicWork> { it.id }
        val calls = mutableListOf<Int>()
        var failed = false
        state.controller.loadComicSearch("A") { _, page ->
            calls += page
            if (page == 2 && !failed) {
                failed = true
                error("failed")
            }
            if (page == 1) works(100L) else listOf(ComicWork(id = 200L))
        }

        state.loadMore()
        assertEquals("failed", state.error.value)
        assertEquals(30, state.items.value.size)
        state.loadMore()
        assertEquals(listOf(1, 2, 2), calls)
        assertNull(state.error.value)
        assertEquals(31, state.items.value.size)
    }

    @Test
    fun `首载失败后使用相同入口重试并从第一页恢复游标`() = runTest {
        val state = PagedState<ComicWork> { it.id }
        state.controller.loadComicSearch("A") { _, _ -> error("failed") }
        assertEquals("failed", state.error.value)
        val calls = mutableListOf<Int>()
        state.controller.loadComicSearch("A") { _, page ->
            calls += page
            if (page == 1) works(100L) else emptyList()
        }
        state.loadMore()

        assertEquals(listOf(1, 2), calls)
        assertNull(state.error.value)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `不足一整页的搜索结果不会继续请求`() = runTest {
        for (size in listOf(0, 29)) {
            val state = PagedState<ComicWork>()
            var calls = 0
            state.controller.loadComicSearch("A") { _, _ ->
                calls++
                works(100L).take(size)
            }
            state.loadMore()
            assertEquals(1, calls)
            assertFalse(state.hasMore.value)
        }
    }

    @Test
    fun `重复同一关键词重开时旧续页不改变新游标和重试位置`() = runTest {
        val state = PagedState<ComicWork> { it.id }
        val old = CompletableDeferred<List<ComicWork>>()
        val pages = mutableListOf<Int>()
        state.controller.loadComicSearch("A") { _, page ->
            pages += page
            if (page == 1) works(1L) else old.await()
        }
        val oldJob = launch { state.loadMore() }
        runCurrent()
        state.controller.loadComicSearch("A") { _, page ->
            pages += page
            if (page == 1) works(100L) else emptyList()
        }
        old.complete(works(31L))
        oldJob.join()
        assertEquals(works(100L), state.items.value)
        assertTrue(state.hasMore.value)
        state.loadMore()
        assertEquals(listOf(1, 2, 1, 2), pages)
        assertFalse(state.hasMore.value)
    }

    private fun works(firstId: Long) = List(30) { ComicWork(id = firstId + it) }
}
