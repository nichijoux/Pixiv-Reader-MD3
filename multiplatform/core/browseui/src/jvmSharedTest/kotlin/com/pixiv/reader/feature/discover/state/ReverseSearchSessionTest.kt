package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.network.search.SourceResults
import com.pixiv.reader.core.network.search.SourceSearchException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReverseSearchSessionTest {
    @Test fun httpAndProviderCodesGiveTheSameFeedbackAndKeepTheSelection() = runBlocking {
        val session = ReverseSearchSession<String>(this)
        for ((status, expected) in listOf(
            -1 to ReverseSearchError.InvalidApiKey, 401 to ReverseSearchError.InvalidApiKey,
            403 to ReverseSearchError.InvalidApiKey, -2 to ReverseSearchError.RateLimited,
            429 to ReverseSearchError.RateLimited, -100 to ReverseSearchError.EmptyImage,
            500 to ReverseSearchError.Generic(""),
        )) {
            session.submit("image") { throw SourceSearchException(status) }
            yield()
            assertEquals("image", session.state.value.selected)
            assertEquals(expected, session.state.value.error)
            assertNull(session.state.value.result)
            assertFalse(session.state.value.busy)
        }
        session.submit("image") { error("private-server-response") }
        yield()
        assertEquals(ReverseSearchError.Generic(""), session.state.value.error)
        session.submit("image") { SourceResults(emptyList(), 0) }
        yield()
        assertNull(session.state.value.error)
        assertEquals(SourceResults(emptyList(), 0), session.state.value.result)
    }

    @Test fun closingAccountScopeDiscardsAnUncooperativeUpload() = runBlocking {
        val owner = Job()
        val old = ReverseSearchSession<String>(CoroutineScope(coroutineContext + owner))
        val released = CompletableDeferred<Unit>()
        old.submit("previous") {
            withContext(NonCancellable) { released.await() }
            SourceResults(emptyList(), 9)
        }
        yield()
        owner.cancel()
        val current = ReverseSearchSession<String>(this)
        current.submit("current") { SourceResults(emptyList(), 1) }
        released.complete(Unit)
        owner.join()
        yield()
        assertEquals(ReverseSearchState("previous"), old.state.value)
        assertEquals(1, current.state.value.result?.remaining)
    }

    @Test fun cancellationAndLateResponseCannotClearANewerRequestOrItsQuota() = runBlocking {
        val session = ReverseSearchSession<String>(this)
        val previous = CompletableDeferred<Unit>()
        val next = CompletableDeferred<Unit>()
        var calls = 0
        session.submit("old") {
            calls++
            withContext(NonCancellable) { previous.await() }
            SourceResults(emptyList(), 1)
        }
        yield()
        repeat(2) {
            session.submit("new") { calls++; next.await(); SourceResults(emptyList(), 6) }
        }
        previous.complete(Unit)
        yield()
        assertTrue(session.state.value.busy)
        next.complete(Unit)
        yield()
        assertEquals(2, calls)
        assertEquals("new", session.state.value.selected)
        assertEquals(6, session.state.value.result?.remaining)
        session.submit("cancel") { throw CancellationException() }
        yield()
        assertEquals(ReverseSearchState("cancel"), session.state.value)
        session.invalidSelection()
        assertNull(session.state.value.selected)
        assertEquals(ReverseSearchError.EmptyImage, session.state.value.error)
    }
}
