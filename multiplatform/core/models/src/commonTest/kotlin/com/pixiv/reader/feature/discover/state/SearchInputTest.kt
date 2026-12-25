package com.pixiv.reader.feature.discover.state

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchInputTest {
    @Test fun returningToSearchCannotResubmitTheInitialQuery() {
        val launches = SearchDelivery()
        assertEquals("作品", launches.take(" 作品 ", SearchType.ILLUST))
        assertEquals(null, launches.take("作品", SearchType.ILLUST))
        assertEquals("作品", launches.take("作品", SearchType.NOVEL))
        assertEquals("作品", launches.take("作品", SearchType.NOVEL, 1))
        assertEquals(null, launches.take("作品", SearchType.NOVEL, 1))
        assertEquals(null, launches.take(null))
        assertEquals("作品", launches.take("作品", SearchType.NOVEL, 1))
    }

    @Test fun typingKeepsTheCommittedQueryUntilExplicitSubmitOrClear() {
        val first = SearchInput().edit(" sky ").submit()
        assertEquals("sky", first.draft)
        assertFalse(first.changed)
        val edited = first.edit(" sea ")
        assertEquals("sky", edited.submitted)
        assertEquals(" sea ", edited.draft)
        assertTrue(edited.changed)
        assertEquals("sea", edited.submit().submitted)
        assertNull(edited.edit(" ").submitted)
    }

    @Test fun suggestionsCancelBeforeDebounceAndIgnoreNonCooperativeReplies() = runTest {
        val calls = mutableListOf<String>()
        val replies = mutableListOf<String>()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fun change(value: String) = launch {
            replies += SearchInput(value).suggestions(false) { word ->
                calls += word
                if (word == "old") {
                    started.complete(Unit)
                    withContext(NonCancellable) { release.await() }
                }
                listOf(word)
            }
        }
        val cancelled = change("unsubmitted")
        kotlinx.coroutines.delay(100)
        cancelled.cancel()
        val old = change("old")
        started.await()
        old.cancel()
        change(" new ").join()
        release.complete(Unit)
        old.join()
        assertEquals(listOf("old", "new"), calls)
        assertEquals(listOf("new"), replies)
    }

    @Test fun linksIdsCommittedWordsAndErrorsNeverBecomeSuggestions() = runTest {
        val calls = mutableListOf<String>()
        for (input in listOf(SearchInput(" 1 "), SearchInput(""), SearchInput("pixiv://account/login"),
            SearchInput("https://example.invalid/"), SearchInput("x".repeat(81)), SearchInput().submit("sea"))) {
            assertTrue(input.suggestions(false) { calls += it; listOf(it) }.isEmpty())
        }
        assertTrue(SearchInput("tag").suggestions(true) { calls += it; listOf(it) }.isEmpty())
        assertTrue(calls.isEmpty())
        assertTrue(SearchInput("stars").suggestions(false) { error("offline") }.isEmpty())
    }
}
