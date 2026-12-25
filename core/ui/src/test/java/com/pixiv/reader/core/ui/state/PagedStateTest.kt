package com.pixiv.reader.core.ui.state

import com.pixiv.api.Pageable
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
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

private data class FakePage<T>(
    override val items: List<T>,
    override val nextPageUrl: String? = null,
) : Pageable<T>

@OptIn(ExperimentalCoroutinesApi::class)
class PagedStateTest {
    private val filter = FeedFilter(ContentFilterConfig(true, true), setOf("cloud"), setOf(77))

    private fun filteredState() = PagedState(
        ranked = true,
        accepts = { row: Row -> filter.accepts(row.adult, row.ai, row.muted, row.author, row.tags) { it } },
        keySelector = Row::id,
    )

    @Test fun missingRankSlotsStillCountAcrossPagesAndNeverReachCardKeys() = runTest {
        val requested = mutableListOf<String?>()
        val state = PagedState<Row?>(
            ranked = true, accepts = { requireNotNull(it).id > 0L }, keySelector = { requireNotNull(it).id },
        )
        state.loadInitial(
            fetch = { requested += null; FakePage(FeedSamples.missingSlots, "a") },
            fetchNext = { requested += it; FakePage(FeedSamples.missingTail, "a") },
        )
        assertEquals(listOf(3), state.ranks.value)
        repeat(2) { state.loadMore() }
        assertEquals(listOf(null, "a"), requested)
        assertEquals(FeedSamples.missingIds, state.items.value.map { requireNotNull(it).id })
        assertEquals(FeedSamples.missingRanks, state.ranks.value)
        assertFalse(state.hasMore.value)
    }

    @Test fun sharedPagesKeepRawRanksAndTerminateCursorCycle() = runTest {
        val state = filteredState()
        val requested = mutableListOf<String?>()
        state.loadInitial(
            fetch = { requested += null; FakePage(FeedSamples.hidden, "a") },
            fetchNext = { cursor ->
                requested += cursor
                when (cursor) {
                    "a" -> FakePage(FeedSamples.firstVisible, "b")
                    "b" -> FakePage(FeedSamples.last, "a")
                    else -> error("unexpected cursor")
                }
            },
        )
        assertEquals(listOf(4L, 6L), state.items.value.map { it.id })
        repeat(4) { state.loadMore() }
        assertEquals(FeedSamples.cursors, requested)
        assertEquals(FeedSamples.expected, state.items.value.map { it.id })
        assertEquals(FeedSamples.ranks, state.ranks.value)
        assertFalse(state.hasMore.value)
    }

    @Test fun sharedEmptyPagesStopAtFourAndKeepCursorForManualRetry() = runTest {
        val state = filteredState()
        val calls = mutableListOf<String?>()
        state.loadInitial(
            fetch = { calls += null; FakePage(FeedSamples.filtered, "1") },
            fetchNext = { cursor ->
                calls += cursor
                if (cursor == "4") FakePage(FeedSamples.refresh, "4")
                else FakePage(FeedSamples.filtered, calls.size.toString())
            },
        )
        assertEquals(listOf(null, "1", "2", "3"), calls)
        assertTrue(state.items.value.isEmpty())
        assertTrue(state.hasMore.value)
        state.loadMore()
        assertEquals(FeedSamples.refresh, state.items.value)
        assertEquals(listOf(9), state.ranks.value)
        assertFalse(state.hasMore.value)
    }

    @Test fun sharedLatePageDoesNotConsumeRefreshedCursor() = runTest {
        val state = filteredState()
        val release = CompletableDeferred<Unit>()
        state.loadInitial(
            fetch = { FakePage(FeedSamples.firstVisible, "a") },
            fetchNext = { release.await(); FakePage(FeedSamples.last, "b") },
        )
        val late = launch { state.loadMore() }
        runCurrent()
        state.refreshPreserving({ FakePage(FeedSamples.refresh, "a") }, { FakePage(FeedSamples.firstVisible, "a") })
        release.complete(Unit)
        late.join()
        assertEquals(FeedSamples.refresh, state.items.value)
        assertTrue(state.hasMore.value)
        state.loadMore()
        assertEquals(listOf(8L, 4L, 6L), state.items.value.map { it.id })
        assertEquals(listOf(1, 2, 5), state.ranks.value)
        assertFalse(state.hasMore.value)
    }

    @Test fun cancellationDoesNotConsumeAnEmptyPageOrRank() = runTest {
        val state = filteredState()
        val cursors = mutableListOf<String>()
        state.loadInitial({ FakePage(FeedSamples.refresh, "a") }, { cursor ->
            cursors += cursor
            when {
                cursor == "a" -> FakePage(FeedSamples.hidden, "b")
                cursors.size == 2 -> awaitCancellation()
                else -> FakePage(FeedSamples.firstVisible)
            }
        })
        val job = launch { state.loadMore() }
        runCurrent()
        job.cancelAndJoin()
        assertNull(state.error.value)
        assertFalse(state.isLoadingMore.value)
        state.loadMore()
        assertEquals(listOf("a", "b", "a", "b"), cursors)
        assertEquals(listOf(1, 5, 8), state.ranks.value)
    }

    @Test fun repeatedCursorsStopAcrossCallsButCanRetryAfterFailure() = runTest {
        val state = PagedState<Row> { it.id }
        val requested = mutableListOf<String?>()
        state.loadInitial(
            fetch = { requested += null; FakePage(FeedSamples.hidden, "a") },
            fetchNext = { cursor ->
                requested += cursor
                if (requested.size == 2) error("offline")
                if (cursor == "a") FakePage(FeedSamples.firstVisible, "b") else FakePage(FeedSamples.last, "a")
            },
        )
        state.loadMore()
        assertTrue(state.hasMore.value)
        assertEquals("offline", state.error.value)
        repeat(5) { state.loadMore() }
        assertEquals(listOf(null, "a", "a", "b"), requested)
        assertFalse(state.hasMore.value)
        state.loadInitial({ FakePage(FeedSamples.refresh, " ") }, { error("blank cursor") })
        assertFalse(state.hasMore.value)
    }

    @Test
    fun nullMessageFailureStillExposesRetryState() = runTest {
        val state = PagedState<Int> { it }
        state.loadInitial({ throw java.io.EOFException() }, { FakePage(emptyList()) })
        assertEquals("", state.error.value)
        state.loadInitial({ FakePage(listOf(1), "next") }, { throw java.net.SocketTimeoutException() })
        state.loadMore()
        assertEquals("", state.error.value)
        assertTrue(state.hasMore.value)
    }

    @Test
    fun `撤销保留后续分页和其他删除且不能跨查询恢复`() = runTest {
        val state = PagedState<Int> { it }
        state.loadInitial({ FakePage(listOf(1, 2, 3), "next") }, { FakePage(listOf(4)) })
        val restore = checkNotNull(state.removeByKey(2))
        state.removeByKey(3)
        state.loadMore()
        restore()
        restore()
        assertEquals(listOf(1, 2, 4), state.items.value)
        val old = checkNotNull(state.removeByKey(1))
        state.reset()
        state.restoreSnapshot(listOf(7), null)
        old()
        assertEquals(listOf(7), state.items.value)
    }

    @Test
    fun `静默刷新失败后仍能撤销而成功替换后不能插回旧项`() = runTest {
        val state = PagedState<Int> { it }
        state.restoreSnapshot(listOf(1, 2), null)
        val restore = checkNotNull(state.removeByKey(1))
        state.refreshPreserving({ error("失败") }, { FakePage(emptyList()) })
        restore()
        assertEquals(listOf(1, 2), state.items.value)
        val old = checkNotNull(state.removeByKey(2))
        state.refreshPreserving({ FakePage(listOf(7)) }, { FakePage(emptyList()) })
        old()
        assertEquals(listOf(7), state.items.value)
    }

    @Test
    fun `连续分页只提取新增页的键并保留空键`() = runTest {
        var calls = 0
        val state = PagedState<Int> { id ->
            calls++
            id.takeIf { it > 0 }
        }
        state.loadInitial(
            fetch = { FakePage(listOf(1, 1, 0), "2") },
            fetchNext = { FakePage(listOf(1, it.toInt(), 0), (it.toInt() + 1).toString()) },
        )
        repeat(99) { state.loadMore() }
        assertEquals(300, calls)
        assertEquals((1..100).flatMap { listOf(it, 0) }, state.items.value)
        val restore = checkNotNull(state.removeByKey(1))
        state.loadMore()
        assertEquals(listOf(1, 101, 0), state.items.value.takeLast(3))
        restore()
        assertEquals(1, state.items.value.count { it == 1 })
        assertEquals(1, state.items.value.count { it == 101 })
    }

    @Test
    fun `静默刷新期间不能串用旧游标且失败后沿用旧请求`() = runTest {
        val state = PagedState<Int> { it }
        state.loadInitial({ FakePage(listOf(1), "old") }, { FakePage(listOf(2)) })
        val wait = CompletableDeferred<FakePage<Int>>()
        val job = launch {
            state.refreshPreserving({ wait.await() }, { FakePage(listOf(99)) })
        }
        runCurrent()
        state.loadMore()
        assertEquals(listOf(1), state.items.value)
        wait.completeExceptionally(IllegalStateException("刷新失败"))
        job.join()
        state.loadMore()
        assertEquals(listOf(1, 2), state.items.value)
    }

    @Test
    fun `loadInitial populates items and hasMore from next_url`() = runTest {
        val state = PagedState<Int>()
        val first = FakePage(listOf(1, 2, 3), nextPageUrl = "next://1")
        val second = FakePage(listOf(4, 5, 6), nextPageUrl = null)

        state.loadInitial(fetch = { first }, fetchNext = { url ->
            assertEquals("next://1", url)
            second
        })

        assertEquals(listOf(1, 2, 3), state.items.value)
        assertTrue(state.hasMore.value)
        assertNull(state.error.value)
        assertFalse(state.isLoading.value)
    }

    @Test
    fun `loadMore appends items until next_url is null`() = runTest {
        val state = PagedState<Int>()
        val pages = listOf(
            FakePage(listOf(1, 2), nextPageUrl = "u1"),
            FakePage(listOf(3, 4), nextPageUrl = "u2"),
            FakePage(listOf(5), nextPageUrl = null),
        )
        var calls = 0

        state.loadInitial(
            fetch = { pages[0] },
            fetchNext = { _ -> pages[++calls] },
        )
        state.loadMore()
        state.loadMore()

        assertEquals(listOf(1, 2, 3, 4, 5), state.items.value)
        assertFalse(state.hasMore.value)
        // 没有 next_url 时 loadMore 不再请求
        calls = 100
        state.loadMore()
        assertEquals(100, calls)
    }

    @Test
    fun `error is captured and hasMore disabled`() = runTest {
        val state = PagedState<Int>()

        state.loadInitial(
            fetch = { throw RuntimeException("boom") },
            fetchNext = { _ -> FakePage(emptyList()) },
        )

        assertEquals(emptyList<Int>(), state.items.value)
        assertEquals("boom", state.error.value)
        assertFalse(state.hasMore.value)
        assertFalse(state.isLoading.value)
    }

    @Test
    fun `refresh discards a previous loadMore result even without reset`() = runTest {
        val state = PagedState<Int>()
        val oldPage = CompletableDeferred<FakePage<Int>>()
        state.loadInitial(
            fetch = { FakePage(listOf(1), "old-next") },
            fetchNext = { oldPage.await() },
        )
        val oldLoad = launch { state.loadMore() }
        runCurrent()

        state.loadInitial(
            fetch = { FakePage(listOf(7), "new-next") },
            fetchNext = { FakePage(listOf(8)) },
        )
        assertFalse(state.isLoadingMore.value)
        oldPage.complete(FakePage(listOf(2)))
        oldLoad.join()

        assertEquals(listOf(7), state.items.value)
        state.loadMore()
        assertEquals(listOf(7, 8), state.items.value)
    }

    @Test
    fun `old loadMore failure cannot overwrite an in-flight refresh`() = runTest {
        val state = PagedState<Int>()
        val oldPage = CompletableDeferred<FakePage<Int>>()
        val newPage = CompletableDeferred<FakePage<Int>>()
        state.loadInitial(
            fetch = { FakePage(listOf(1), "old-next") },
            fetchNext = { oldPage.await() },
        )
        val oldLoad = launch { state.loadMore() }
        runCurrent()
        val refresh = launch {
            state.loadInitial(fetch = { newPage.await() }, fetchNext = { FakePage(emptyList()) })
        }
        runCurrent()

        oldPage.completeExceptionally(IllegalStateException("stale error"))
        oldLoad.join()
        assertNull(state.error.value)
        assertTrue(state.isLoading.value)

        newPage.complete(FakePage(listOf(7)))
        refresh.join()
        assertEquals(listOf(7), state.items.value)
        assertFalse(state.isLoading.value)
    }

    @Test
    fun `failed refresh prevents loading an old cursor`() = runTest {
        val state = PagedState<Int>()
        var nextCalls = 0
        state.loadInitial(
            fetch = { FakePage(listOf(1), "old-next") },
            fetchNext = { FakePage(listOf(2)) },
        )
        state.loadInitial(
            fetch = { error("refresh failed") },
            fetchNext = { nextCalls++; FakePage(listOf(3)) },
        )
        state.loadMore()

        assertEquals(0, nextCalls)
        assertEquals(listOf(1), state.items.value)
        assertEquals("refresh failed", state.error.value)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `reset clears items and re-enables hasMore`() = runTest {
        val state = PagedState<Int>()
        state.loadInitial(
            fetch = { FakePage(listOf(1, 2), nextPageUrl = "u1") },
            fetchNext = { _ -> FakePage(emptyList()) },
        )
        state.reset()
        assertEquals(emptyList<Int>(), state.items.value)
        assertTrue(state.hasMore.value)
        assertNull(state.error.value)
        assertFalse(state.isLoading.value)
    }

    @Test
    fun `reset during in-flight load allows immediate reload and discards stale result`() = runTest {
        val state = PagedState<Int>()
        // 首载 fetch 挂起（模拟慢请求，isLoading 已置位）
        val releaseFirst = CompletableDeferred<Unit>()
        val firstLoad = launch {
            state.loadInitial(
                fetch = {
                    releaseFirst.await()
                    FakePage(listOf(1, 2))
                },
                fetchNext = { _ -> FakePage(emptyList()) },
            )
        }
        runCurrent() // 推进到 fetch 挂起
        assertTrue(state.isLoading.value)

        // 下拉刷新语义：首载未完成时 reset + 重新 loadInitial 必须真正重拉（不被 isLoading 幂等忽略）
        state.reset()
        assertFalse(state.isLoading.value)
        state.loadInitial(
            fetch = { FakePage(listOf(7, 8, 9)) },
            fetchNext = { _ -> FakePage(emptyList()) },
        )
        assertEquals(listOf(7, 8, 9), state.items.value)
        assertFalse(state.isLoading.value)

        // 放行旧请求：过期代次结果必须丢弃，不能覆盖新数据
        releaseFirst.complete(Unit)
        runCurrent()
        assertEquals(listOf(7, 8, 9), state.items.value)
        firstLoad.join()
    }

    @Test
    fun `reset during in-flight loadMore discards stale append and unblocks new loadMore`() = runTest {
        val state = PagedState<Int>()
        // 第 2 页 fetch 挂起（模拟慢请求，isLoadingMore 已置位）
        val releaseSecond = CompletableDeferred<Unit>()
        state.loadInitial(
            fetch = { FakePage(listOf(1, 2), nextPageUrl = "u1") },
            fetchNext = { _ ->
                releaseSecond.await()
                FakePage(listOf(3, 4))
            },
        )
        val stale = launch { state.loadMore() }
        runCurrent() // 推进到 fetch 挂起
        assertTrue(state.isLoadingMore.value)

        // 新搜索语义：reset 作废旧代次并清掉旧 loadMore 标志
        state.reset()
        assertFalse(state.isLoadingMore.value)
        state.loadInitial(
            fetch = { FakePage(listOf(7, 8, 9), nextPageUrl = "u2") },
            fetchNext = { _ -> FakePage(listOf(5, 6)) },
        )
        assertEquals(listOf(7, 8, 9), state.items.value)

        // 放行旧代次 loadMore：过期结果必须丢弃，不能混入新列表
        releaseSecond.complete(Unit)
        runCurrent()
        assertEquals(listOf(7, 8, 9), state.items.value)

        // 新代次 loadMore 不被旧请求卡死，正常追加
        state.loadMore()
        assertEquals(listOf(7, 8, 9, 5, 6), state.items.value)
        assertFalse(state.isLoadingMore.value)
        stale.join()
    }
}
