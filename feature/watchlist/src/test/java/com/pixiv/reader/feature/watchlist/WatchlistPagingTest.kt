package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.ui.state.pageBatch
import com.pixiv.api.model.WatchlistResponse
import com.pixiv.api.model.WatchlistSeries
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.ui.component.card.watchCard
import com.pixiv.reader.core.network.model.watchWork
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchlistPagingTest {
    @Test fun maskedRowNeverReusesTheCachedMetadataOfAnEqualId() {
        val row = WatchlistSeries(11, title = "", mask_text = "hidden")
        val info = SeriesDetailInfo("private", "private", true, 5000)
        val hidden = row.watchWork(false).watchCard(info, "restricted", "manga")
        assertEquals("restricted", hidden.title)
        assertEquals(null, hidden.coverUrl)
        assertEquals(null, hidden.caption)
        assertEquals(0, hidden.totalChars)
        val available = row.copy(title = "open", mask_text = null)
        val manga = available.watchWork(false).watchCard(null, "restricted", "manga")
        assertEquals("manga", manga.coverUrl)
        assertEquals(null, manga.caption)
        assertEquals("private", available.watchWork(true).watchCard(info, "restricted").caption)
    }

    @Test
    fun `连续取消追更的刷新不会被在途首屏吞掉且旧结果不能恢复已删除项`() = runTest {
        val state = PageController<WatchlistSeries>(keyOf = WatchlistSeries::id)
        val initial = CompletableDeferred<WatchlistResponse>()
        val firstRemoval = CompletableDeferred<WatchlistResponse>()
        var calls = 0
        val initialJob = launch {
            state.reload(
                fetch = { calls++; initial.await() },
                fetchNext = { error("unexpected next page") },
            )
        }
        runCurrent()
        val firstJob = launch {
            state.reload(
                fetch = { calls++; firstRemoval.await() },
                fetchNext = { error("unexpected next page") },
            )
        }
        runCurrent()
        state.reload(
            fetch = { calls++; response() },
            fetchNext = { error("unexpected next page") },
        )

        assertEquals(3, calls)
        firstRemoval.complete(response(2L))
        firstJob.join()
        initial.complete(response(1L, 2L))
        initialJob.join()
        assertTrue(state.items.value.isEmpty())
        assertFalse(state.state.value.loading)
    }

    @Test
    fun `旧首屏结束不会清除强制刷新中的 loading`() = runTest {
        val state = PageController<WatchlistSeries>(keyOf = WatchlistSeries::id)
        val old = CompletableDeferred<WatchlistResponse>()
        val fresh = CompletableDeferred<WatchlistResponse>()
        val oldJob = launch {
            state.reload({ old.await() }, { error("unexpected next page") })
        }
        runCurrent()
        val freshJob = launch {
            state.reload({ fresh.await() }, { error("unexpected next page") })
        }
        runCurrent()
        old.complete(response(1L))
        oldJob.join()
        assertTrue(state.state.value.loading)
        assertTrue(state.items.value.isEmpty())

        fresh.complete(response(2L))
        freshJob.join()
        assertEquals(listOf(2L), state.items.value.map { it.id })
        assertFalse(state.state.value.loading)
    }

    @Test
    fun `取消追更后旧续页不能追加且下一次使用新游标`() = runTest {
        val state = PageController<WatchlistSeries>(keyOf = WatchlistSeries::id)
        val oldPage = CompletableDeferred<WatchlistResponse>()
        state.reload(
            fetch = { response(1L, 2L).copy(next_url = "old") },
            fetchNext = { oldPage.await() },
        )
        val oldJob = launch { state.more() }
        runCurrent()
        val cursors = mutableListOf<String>()
        state.reload(
            fetch = { response(2L).copy(next_url = "new") },
            fetchNext = { cursor -> cursors += cursor; response(3L) },
        )
        oldPage.complete(response(1L, 9L))
        oldJob.join()
        state.more()

        assertEquals(listOf("new"), cursors)
        assertEquals(listOf(2L, 3L), state.items.value.map { it.id })
    }

    private suspend fun PageController<WatchlistSeries>.reload(
        fetch: suspend () -> WatchlistResponse,
        fetchNext: suspend (String) -> WatchlistResponse,
    ) = reloadWatchlist({ fetch().pageBatch() }, { fetchNext(it).pageBatch() })

    private fun response(vararg ids: Long) = WatchlistResponse(series = ids.map { WatchlistSeries(id = it) })
}
