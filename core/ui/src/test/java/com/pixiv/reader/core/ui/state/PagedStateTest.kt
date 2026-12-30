package com.pixiv.reader.core.ui.state

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.testing.FeedSamples
import com.pixiv.reader.testing.FeedSamples.Row
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun <T> fakePage(items: List<T>, nextPageUrl: String? = null) = PageBatch(items, nextPageUrl)

@OptIn(ExperimentalCoroutinesApi::class)
class PagedStateTest {
    private val filter = FeedFilter(ContentFilterConfig(true, true), setOf("cloud"), setOf(77))

    private fun filteredState() = PageController(
        ranked = true,
        accepts = { row: Row -> filter.accepts(row.adult, row.ai, row.muted, row.author, row.tags) { it } },
        keyOf = Row::id,
    )

    @Test fun missingRankSlotsStillCountAcrossPagesAndNeverReachCardKeys() = runTest {
        val requested = mutableListOf<String?>()
        val state = PageController<Row?>(
            ranked = true, accepts = { requireNotNull(it).id > 0L }, keyOf = { requireNotNull(it).id },
        )
        state.first(
            fetch = { requested += null; fakePage(FeedSamples.missingSlots, "a") },
            fetchNext = { requested += it; fakePage(FeedSamples.missingTail, "a") },
        )
        assertEquals(listOf(3), state.state.value.ranks)
        repeat(2) { state.more() }
        assertEquals(listOf(null, "a"), requested)
        assertEquals(FeedSamples.missingIds, state.items.value.map { requireNotNull(it).id })
        assertEquals(FeedSamples.missingRanks, state.state.value.ranks)
        assertFalse(state.hasMore.value)
    }

    @Test fun sharedPagesKeepRawRanksAndTerminateCursorCycle() = runTest {
        val state = filteredState()
        val requested = mutableListOf<String?>()
        state.first(
            fetch = { requested += null; fakePage(FeedSamples.hidden, "a") },
            fetchNext = { cursor ->
                requested += cursor
                when (cursor) {
                    "a" -> fakePage(FeedSamples.firstVisible, "b")
                    "b" -> fakePage(FeedSamples.last, "a")
                    else -> error("unexpected cursor")
                }
            },
        )
        assertEquals(listOf(4L, 6L), state.items.value.map { it.id })
        repeat(4) { state.more() }
        assertEquals(FeedSamples.cursors, requested)
        assertEquals(FeedSamples.expected, state.items.value.map { it.id })
        assertEquals(FeedSamples.ranks, state.state.value.ranks)
        assertFalse(state.hasMore.value)
    }

    @Test fun sharedEmptyPagesStopAtFourAndKeepCursorForManualRetry() = runTest {
        val state = filteredState()
        val calls = mutableListOf<String?>()
        state.first(
            fetch = { calls += null; fakePage(FeedSamples.filtered, "1") },
            fetchNext = { cursor ->
                calls += cursor
                if (cursor == "4") fakePage(FeedSamples.refresh, "4")
                else fakePage(FeedSamples.filtered, calls.size.toString())
            },
        )
        assertEquals(listOf(null, "1", "2", "3"), calls)
        assertTrue(state.items.value.isEmpty())
        assertTrue(state.hasMore.value)
        state.more()
        assertEquals(FeedSamples.refresh, state.items.value)
        assertEquals(listOf(9), state.state.value.ranks)
        assertFalse(state.hasMore.value)
    }

    @Test fun sharedLatePageDoesNotConsumeRefreshedCursor() = runTest {
        val state = filteredState()
        val release = CompletableDeferred<Unit>()
        state.first(
            fetch = { fakePage(FeedSamples.firstVisible, "a") },
            fetchNext = { release.await(); fakePage(FeedSamples.last, "b") },
        )
        val late = launch { state.more() }
        runCurrent()
        state.first({ fakePage(FeedSamples.refresh, "a") }, { fakePage(FeedSamples.firstVisible, "a") }, preserve = true)
        release.complete(Unit)
        late.join()
        assertEquals(FeedSamples.refresh, state.items.value)
        assertTrue(state.hasMore.value)
        state.more()
        assertEquals(listOf(8L, 4L, 6L), state.items.value.map { it.id })
        assertEquals(listOf(1, 2, 5), state.state.value.ranks)
        assertFalse(state.hasMore.value)
    }

    @Test fun cancellationDoesNotConsumeAnEmptyPageOrRank() = runTest {
        val state = filteredState()
        val cursors = mutableListOf<String>()
        state.first({ fakePage(FeedSamples.refresh, "a") }, { cursor ->
            cursors += cursor
            when {
                cursor == "a" -> fakePage(FeedSamples.hidden, "b")
                cursors.size == 2 -> awaitCancellation()
                else -> fakePage(FeedSamples.firstVisible)
            }
        })
        val job = launch { state.more() }
        runCurrent()
        job.cancelAndJoin()
        assertNull(state.error.value)
        assertFalse(state.state.value.appending)
        state.more()
        assertEquals(listOf("a", "b", "a", "b"), cursors)
        assertEquals(listOf(1, 5, 8), state.state.value.ranks)
    }

    @Test fun repeatedCursorsStopAcrossCallsButCanRetryAfterFailure() = runTest {
        val state = PageController<Row>(keyOf = Row::id)
        val requested = mutableListOf<String?>()
        state.first(
            fetch = { requested += null; fakePage(FeedSamples.hidden, "a") },
            fetchNext = { cursor ->
                requested += cursor
                if (requested.size == 2) error("offline")
                if (cursor == "a") fakePage(FeedSamples.firstVisible, "b") else fakePage(FeedSamples.last, "a")
            },
        )
        state.more()
        assertTrue(state.hasMore.value)
        assertEquals("offline", state.error.value)
        repeat(5) { state.more() }
        assertEquals(listOf(null, "a", "a", "b"), requested)
        assertFalse(state.hasMore.value)
        state.first({ fakePage(FeedSamples.refresh, " ") }, { error("blank cursor") })
        assertFalse(state.hasMore.value)
    }

    @Test
    fun nullMessageFailureStillExposesRetryState() = runTest {
        val state = PageController<Int>(keyOf = { it })
        state.first({ throw java.io.EOFException() }, { fakePage(emptyList()) })
        assertEquals("", state.error.value)
        state.first({ fakePage(listOf(1), "next") }, { throw java.net.SocketTimeoutException() })
        state.more()
        assertEquals("", state.error.value)
        assertTrue(state.hasMore.value)
    }

    @Test
    fun `撤销保留后续分页和其他删除且不能跨查询恢复`() = runTest {
        val state = PageController<Int>(keyOf = { it })
        state.first({ fakePage(listOf(1, 2, 3), "next") }, { fakePage(listOf(4)) })
        val restore = checkNotNull(state.removeByKey(2))
        state.removeByKey(3)
        state.more()
        restore()
        restore()
        assertEquals(listOf(1, 2, 4), state.items.value)
        val old = checkNotNull(state.removeByKey(1))
        state.reset()
        state.restoreSnapshot(PageBatch(listOf(7), null))
        old()
        assertEquals(listOf(7), state.items.value)
    }

    @Test
    fun `静默刷新失败后仍能撤销而成功替换后不能插回旧项`() = runTest {
        val state = PageController<Int>(keyOf = { it })
        state.restoreSnapshot(PageBatch(listOf(1, 2), null))
        val restore = checkNotNull(state.removeByKey(1))
        state.first({ error("失败") }, { fakePage(emptyList()) }, preserve = true)
        restore()
        assertEquals(listOf(1, 2), state.items.value)
        val old = checkNotNull(state.removeByKey(2))
        state.first({ fakePage(listOf(7)) }, { fakePage(emptyList()) }, preserve = true)
        old()
        assertEquals(listOf(7), state.items.value)
    }

    @Test
    fun `连续分页只提取新增页的键并保留空键`() = runTest {
        var calls = 0
        val state = PageController<Int>(keyOf = { id ->
            calls++
            id.takeIf { it > 0 }
        })
        state.first(
            fetch = { fakePage(listOf(1, 1, 0), "2") },
            fetchNext = { fakePage(listOf(1, it.toInt(), 0), (it.toInt() + 1).toString()) },
        )
        repeat(99) { state.more() }
        assertEquals(300, calls)
        assertEquals((1..100).flatMap { listOf(it, 0) }, state.items.value)
        val restore = checkNotNull(state.removeByKey(1))
        state.more()
        assertEquals(listOf(1, 101, 0), state.items.value.takeLast(3))
        restore()
        assertEquals(1, state.items.value.count { it == 1 })
        assertEquals(1, state.items.value.count { it == 101 })
    }

    @Test
    fun `静默刷新期间不能串用旧游标且失败后沿用旧请求`() = runTest {
        val state = PageController<Int>(keyOf = { it })
        state.first({ fakePage(listOf(1), "old") }, { fakePage(listOf(2)) })
        val wait = CompletableDeferred<PageBatch<Int>>()
        val job = launch {
            state.first({ wait.await() }, { fakePage(listOf(99)) }, preserve = true)
        }
        runCurrent()
        state.more()
        assertEquals(listOf(1), state.items.value)
        wait.completeExceptionally(IllegalStateException("刷新失败"))
        job.join()
        state.more()
        assertEquals(listOf(1, 2), state.items.value)
    }

    @Test
    fun `loadInitial populates items and hasMore from next_url`() = runTest {
        val state = PageController<Int>()
        val first = fakePage(listOf(1, 2, 3), nextPageUrl = "next://1")
        val second = fakePage(listOf(4, 5, 6), nextPageUrl = null)

        state.first(fetch = { first }, fetchNext = { url ->
            assertEquals("next://1", url)
            second
        })

        assertEquals(listOf(1, 2, 3), state.items.value)
        assertTrue(state.hasMore.value)
        assertNull(state.error.value)
        assertFalse(state.state.value.loading)
    }

    @Test
    fun `loadMore appends items until next_url is null`() = runTest {
        val state = PageController<Int>()
        val pages = listOf(
            fakePage(listOf(1, 2), nextPageUrl = "u1"),
            fakePage(listOf(3, 4), nextPageUrl = "u2"),
            fakePage(listOf(5), nextPageUrl = null),
        )
        var calls = 0

        state.first(
            fetch = { pages[0] },
            fetchNext = { _ -> pages[++calls] },
        )
        state.more()
        state.more()

        assertEquals(listOf(1, 2, 3, 4, 5), state.items.value)
        assertFalse(state.hasMore.value)
        // 没有 next_url 时 more 不再请求
        calls = 100
        state.more()
        assertEquals(100, calls)
    }

    @Test
    fun `error is captured and hasMore disabled`() = runTest {
        val state = PageController<Int>()

        state.first(
            fetch = { throw RuntimeException("boom") },
            fetchNext = { _ -> fakePage(emptyList()) },
        )

        assertEquals(emptyList<Int>(), state.items.value)
        assertEquals("boom", state.error.value)
        assertFalse(state.hasMore.value)
        assertFalse(state.state.value.loading)
    }

    @Test
    fun `refresh discards a previous loadMore result even without reset`() = runTest {
        val state = PageController<Int>()
        val oldPage = CompletableDeferred<PageBatch<Int>>()
        state.first(
            fetch = { fakePage(listOf(1), "old-next") },
            fetchNext = { oldPage.await() },
        )
        val oldLoad = launch { state.more() }
        runCurrent()

        state.first(
            fetch = { fakePage(listOf(7), "new-next") },
            fetchNext = { fakePage(listOf(8)) },
        )
        assertFalse(state.state.value.appending)
        oldPage.complete(fakePage(listOf(2)))
        oldLoad.join()

        assertEquals(listOf(7), state.items.value)
        state.more()
        assertEquals(listOf(7, 8), state.items.value)
    }

    @Test
    fun `old loadMore failure cannot overwrite an in-flight refresh`() = runTest {
        val state = PageController<Int>()
        val oldPage = CompletableDeferred<PageBatch<Int>>()
        val newPage = CompletableDeferred<PageBatch<Int>>()
        state.first(
            fetch = { fakePage(listOf(1), "old-next") },
            fetchNext = { oldPage.await() },
        )
        val oldLoad = launch { state.more() }
        runCurrent()
        val refresh = launch {
            state.first(fetch = { newPage.await() }, fetchNext = { fakePage(emptyList()) })
        }
        runCurrent()

        oldPage.completeExceptionally(IllegalStateException("stale error"))
        oldLoad.join()
        assertNull(state.error.value)
        assertTrue(state.state.value.loading)

        newPage.complete(fakePage(listOf(7)))
        refresh.join()
        assertEquals(listOf(7), state.items.value)
        assertFalse(state.state.value.loading)
    }

    @Test
    fun `failed refresh prevents loading an old cursor`() = runTest {
        val state = PageController<Int>()
        var nextCalls = 0
        state.first(
            fetch = { fakePage(listOf(1), "old-next") },
            fetchNext = { fakePage(listOf(2)) },
        )
        state.first(
            fetch = { error("refresh failed") },
            fetchNext = { nextCalls++; fakePage(listOf(3)) },
        )
        state.more()

        assertEquals(0, nextCalls)
        assertEquals(listOf(1), state.items.value)
        assertEquals("refresh failed", state.error.value)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `reset clears items and re-enables hasMore`() = runTest {
        val state = PageController<Int>()
        state.first(
            fetch = { fakePage(listOf(1, 2), nextPageUrl = "u1") },
            fetchNext = { _ -> fakePage(emptyList()) },
        )
        state.reset()
        assertEquals(emptyList<Int>(), state.items.value)
        assertTrue(state.hasMore.value)
        assertNull(state.error.value)
        assertFalse(state.state.value.loading)
    }

    @Test
    fun `reset during in-flight load allows immediate reload and discards stale result`() = runTest {
        val state = PageController<Int>()
        // 首载 fetch 挂起（模拟慢请求，loading 已置位）
        val releaseFirst = CompletableDeferred<Unit>()
        val firstLoad = launch {
            state.first(
                fetch = {
                    releaseFirst.await()
                    fakePage(listOf(1, 2))
                },
                fetchNext = { _ -> fakePage(emptyList()) },
            )
        }
        runCurrent() // 推进到 fetch 挂起
        assertTrue(state.state.value.loading)

        // 下拉刷新语义：首载未完成时 reset + 重新 first 必须真正重拉（不被 loading 幂等忽略）
        state.reset()
        assertFalse(state.state.value.loading)
        state.first(
            fetch = { fakePage(listOf(7, 8, 9)) },
            fetchNext = { _ -> fakePage(emptyList()) },
        )
        assertEquals(listOf(7, 8, 9), state.items.value)
        assertFalse(state.state.value.loading)

        // 放行旧请求：过期代次结果必须丢弃，不能覆盖新数据
        releaseFirst.complete(Unit)
        runCurrent()
        assertEquals(listOf(7, 8, 9), state.items.value)
        firstLoad.join()
    }

    @Test
    fun `reset during in-flight loadMore discards stale append and unblocks new loadMore`() = runTest {
        val state = PageController<Int>()
        // 第 2 页 fetch 挂起（模拟慢请求，appending 已置位）
        val releaseSecond = CompletableDeferred<Unit>()
        state.first(
            fetch = { fakePage(listOf(1, 2), nextPageUrl = "u1") },
            fetchNext = { _ ->
                releaseSecond.await()
                fakePage(listOf(3, 4))
            },
        )
        val stale = launch { state.more() }
        runCurrent() // 推进到 fetch 挂起
        assertTrue(state.state.value.appending)

        // 新搜索语义：reset 作废旧代次并清掉旧 appending 标志
        state.reset()
        assertFalse(state.state.value.appending)
        state.first(
            fetch = { fakePage(listOf(7, 8, 9), nextPageUrl = "u2") },
            fetchNext = { _ -> fakePage(listOf(5, 6)) },
        )
        assertEquals(listOf(7, 8, 9), state.items.value)

        // 放行旧代次 more：过期结果必须丢弃，不能混入新列表
        releaseSecond.complete(Unit)
        runCurrent()
        assertEquals(listOf(7, 8, 9), state.items.value)

        // 新代次 more 不被旧请求卡死，正常追加
        state.more()
        assertEquals(listOf(7, 8, 9, 5, 6), state.items.value)
        assertFalse(state.state.value.appending)
        stale.join()
    }
}
