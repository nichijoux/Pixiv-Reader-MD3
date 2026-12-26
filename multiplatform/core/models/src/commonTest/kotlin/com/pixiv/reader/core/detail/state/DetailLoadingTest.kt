package com.pixiv.reader.core.detail.state

import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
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
            loadSeries = { _, _ ->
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
