package com.pixiv.reader.feature.follow.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FollowTimelineTest {
    private fun stream(fetch: suspend (String?) -> Pair<List<Long>, String?>) =
        FollowStream<Long>({ it }, { it > 0 }, fetch)

    @Test fun cancelledPairDoesNotConsumeTheCompletedSource() = runTest {
        val started = CompletableDeferred<Unit>()
        val art = mutableListOf<String?>()
        var slow = true
        val timeline = FollowTimeline(
            stream { cursor ->
                art += cursor
                if (cursor == null) listOf(1L) to "a" else listOf(2L) to null
            },
            stream { cursor ->
                if (cursor == null) listOf(3L) to "b" else {
                    if (slow) {
                        started.complete(Unit)
                        awaitCancellation()
                    }
                    listOf(4L) to null
                }
            },
        ) { left, right -> left + right }
        timeline.load()
        val previous = timeline.state.value
        val pending = launch { timeline.load() }
        started.await()
        timeline.load()
        pending.cancelAndJoin()
        assertEquals(previous, timeline.state.value)
        slow = false
        timeline.load()
        assertEquals(listOf(null, "a", "a"), art)
        assertEquals(listOf(1L, 2L, 3L, 4L), timeline.state.value.items)
    }

    @Test fun retryDoesNotAdvanceTheGoodSourceOrLosePreviousPages() = runTest {
        val books = mutableListOf<String?>()
        var fail = true
        val timeline = FollowTimeline(
            stream { if (it == null) listOf(1L) to "a" else if (fail) error("offline") else listOf(2L) to null },
            stream { books += it; listOf(10L + books.size) to "page-${books.size}" },
        ) { left, right -> left + right }
        timeline.load()
        timeline.load()
        assertEquals(listOf(1L, 11L, 12L), timeline.state.value.items)
        assertEquals("a", timeline.state.value.cursors[FollowSource.ILLUST])
        assertTrue(timeline.state.value.hasError(FollowType.ILLUST))
        assertFalse(timeline.state.value.hasError(FollowType.NOVEL))
        fail = false
        timeline.load()
        assertEquals(listOf(null, "page-1"), books)
        assertEquals(listOf(1L, 2L, 11L, 12L), timeline.state.value.items)
        assertFalse(timeline.state.value.hasMore(FollowType.ILLUST))
    }

    @Test fun failedRefreshRetriesFirstPageWhileFilteredSourceRetainsManualCursor() = runTest {
        val requests = mutableListOf<String?>()
        var fail = false
        var offset = 0
        val timeline = FollowTimeline(
            stream { requests += it; if (fail) error("refresh") else listOf(requests.size.toLong()) to "next" },
            stream { listOf(if (++offset > 4) 7L else -1L) to offset.toString() },
        ) { left, right -> left + right }
        timeline.load()
        assertEquals(4, offset)
        assertEquals("4", timeline.state.value.cursors[FollowSource.NOVEL])
        fail = true
        timeline.load(FollowType.ILLUST, refresh = true)
        assertEquals(listOf(1L), timeline.state.value.items)
        fail = false
        timeline.load()
        assertEquals(listOf<String?>(null, null, null), requests)
        assertEquals(listOf(3L), timeline.state.value.items)
        timeline.load(FollowType.NOVEL)
        assertEquals(listOf(3L, 7L), timeline.state.value.items)
    }
}
