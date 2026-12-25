package com.pixiv.reader.core.detail.state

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
