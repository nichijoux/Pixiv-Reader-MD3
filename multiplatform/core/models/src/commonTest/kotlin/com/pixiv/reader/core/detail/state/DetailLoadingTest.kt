package com.pixiv.reader.core.detail.state

import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DetailLoadingTest {
    @Test fun novelPreviewFindsTheCurrentChapterBeyondHiddenPagesAndKeepsTheWatchState() = runTest {
        val current = Work(29769347L, Kind.NOVEL, "当前篇", Creator(31, "作者"), seriesId = 12795527L)
        val hidden = current.copy(id = 1, muted = true)
        val adult = current.copy(id = 2, adult = true)
        val other = current.copy(id = 3, title = "上一章")
        val requests = mutableListOf<String?>()
        val controller = DetailController<Work>(
            this, 0, "novel", fetch = { current }, project = { it }, rememberVisit = {},
            loadSeries = { _, id, cursor ->
                assertEquals(current.seriesId, id)
                requests += cursor
                when (cursor) {
                    null -> DetailSeries(true, listOf(hidden), "30")
                    "30" -> DetailSeries(null, listOf(adult, other), "61")
                    "61" -> DetailSeries(false, listOf(other), "92")
                    "92" -> DetailSeries(null, listOf(current), "next")
                    else -> error("已找到当前章，不应预取下一页")
                }
            },
        )
        controller.switchTo(current.id)
        testScheduler.advanceUntilIdle()
        val result = requireNotNull(controller.state.value.series)
        assertEquals(listOf(null, "30", "61", "92"), requests)
        assertEquals(true, result.watching)
        assertFalse(result.loading || result.failed)
        assertEquals(listOf(other, current), result.visible(FeedFilter(ContentFilterConfig(hideR18 = true))))
        assertEquals(listOf(adult, other, current), result.visible(FeedFilter()))
    }

    @Test fun previewStopsAtItsBudgetAndRetriesOnlyTheFailedCursor() = runTest {
        val current = Work(91, Kind.NOVEL, "本章", Creator(31, "作者"), seriesId = 7)
        val requests = mutableListOf<String?>()
        var retry = false
        val controller = DetailController<Work>(
            this, 0, "novel", fetch = { current }, project = { it }, rememberVisit = {},
            loadSeries = { _, _, cursor ->
                requests += cursor
                when (cursor) {
                    null -> DetailSeries(false, listOf(current.copy(id = 1)), "1")
                    "4" -> if (retry) DetailSeries(null, listOf(current), "1") else error("断线")
                    else -> DetailSeries(null, cursor = (cursor.toInt() + 1).toString())
                }
            },
        )
        controller.switchTo(current.id)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(null, "1", "2", "3"), requests)
        controller.moreSeries()
        controller.moreSeries()
        testScheduler.advanceUntilIdle()
        val failed = requireNotNull(controller.state.value.series)
        assertTrue(failed.failed && !failed.loading)
        assertEquals(listOf(1L), failed.preview.map { it.id })
        retry = true
        controller.moreSeries()
        testScheduler.advanceUntilIdle()
        controller.moreSeries()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(null, "1", "2", "3", "4", "4"), requests)
        assertEquals(DetailSeries(false, listOf(current.copy(id = 1), current)), controller.state.value.series)
    }

    @Test fun lateDetailAndCommentCannotFollowTheSameIdAcrossTypesOrBack() = runTest {
        val selection = DetailSelection(11)
        val comment = selection.currentCheck()
        val release = CompletableDeferred<Unit>()
        val shown = mutableListOf<String>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            selection.load({ release.await(); "first" }, { result, _ -> shown += result }, { shown += "failure" })
        }
        assertTrue(selection.switchTo(22))
        val second = launch(start = CoroutineStart.UNDISPATCHED) {
            selection.load<String>({ release.await(); error("stale") }, { _, _ -> shown += "second" }, { shown += "stale" })
        }
        assertTrue(selection.switchTo(11))
        val image = selection.currentCheck()
        assertTrue(selection.switchTo(11, "novel"))
        assertFalse(selection.switchTo(11, "novel"))
        selection.load({ it }, { value, _ -> shown += "novel:$value" }, { throw it })
        release.complete(Unit)
        first.join()
        second.join()
        assertFalse(comment())
        assertFalse(image())
        assertEquals(listOf("novel:11"), shown)
    }

    @Test fun retryReplacesReadingAndAuthorRequestsWithoutInvalidatingCurrentWrites() = runTest {
        val selection = DetailSelection(31, "novel")
        val write = selection.currentCheck()
        val pending = CompletableDeferred<Unit>()
        val shown = mutableListOf<String>()
        val previous = launch(start = CoroutineStart.UNDISPATCHED) {
            selection.load({ "card" }, { value, current ->
                shown += value
                pending.await()
                if (current()) shown += "old progress"
            }, { shown += "old error" })
        }
        selection.load<String>({ error("offline") }, { _, _ -> error("no result") }, { shown += "retry" })
        selection.load({ "full" }, { value, _ -> shown += value }, { throw it })
        pending.complete(Unit)
        previous.join()
        assertEquals(listOf("card", "retry", "full"), shown)
        assertTrue(write())
    }

    @Test fun reusedIdKeepsTypedCacheAndIgnoresLateSeriesPreview() = runTest {
        val author = Creator(31, "画师")
        val image = Work(9, Kind.ILLUST, "图", author, seriesId = 1)
        val novel = Work(9, Kind.NOVEL, "书", author, seriesId = 1)
        val release = CompletableDeferred<Unit>()
        val pending = CompletableDeferred<Unit>()
        val requests = mutableListOf(image, novel)
        var visits = 0
        val controller = DetailController<Work>(
            this, 0, "illust", fetch = { requests.removeAt(0) }, project = { it },
            rememberVisit = {}, cacheLimit = 2,
            loadSeries = { _, _, _ ->
                if (++visits == 1) {
                    pending.complete(Unit)
                    withContext(NonCancellable) { release.await() }
                    DetailSeries(false)
                } else DetailSeries(true)
            },
        )
        controller.switchTo(9)
        pending.await()
        controller.switchTo(9, "novel")
        assertEquals(novel, controller.state.value.work)
        controller.switchTo(9, "illust")
        release.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(image, controller.state.value.work)
        assertTrue(controller.state.value.series?.watching == true)
        assertTrue(requests.isEmpty())
    }

    @Test fun closingThePageDiscardsAnUncooperativeResult() = runTest {
        val selection = DetailSelection(37)
        val pending = CompletableDeferred<Unit>()
        var delivered = false
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            selection.load({ withContext(NonCancellable) { pending.await() } },
                { _, _ -> delivered = true }, { delivered = true })
        }
        request.cancel()
        pending.complete(Unit)
        request.join()
        assertFalse(delivered)
    }
}
