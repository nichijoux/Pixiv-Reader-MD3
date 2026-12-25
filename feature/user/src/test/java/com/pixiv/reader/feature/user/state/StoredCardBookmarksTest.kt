package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.bookmarkUnknownIfAbsent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StoredCardBookmarksTest {
    @Test
    fun anExistingBookmarkIsShownWithoutRewritingItsSettings() = runTest {
        val actions = mutableListOf<String>()
        bookmarkUnknownIfAbsent({ 1L }, { false }, { true }, { actions += "show" }, { actions += "add" })
        assertEquals(listOf("show"), actions)
    }

    @Test
    fun anUnbookmarkedWorkIsAddedAfterLookup() = runTest {
        val actions = mutableListOf<String>()
        bookmarkUnknownIfAbsent(
            { 1L },
            { false },
            { actions += "lookup"; false },
            { actions += "show" },
            { actions += "add" },
        )
        assertEquals(listOf("lookup", "add"), actions)
    }

    @Test
    fun aResultFromAnOldSessionOrSupersededByLiveStateIsDiscarded() = runTest {
        var epoch: Long = 1L
        var known = false
        val actions = mutableListOf<String>()
        bookmarkUnknownIfAbsent({ epoch }, { false }, { epoch++; false }, { actions += "show" }, { actions += "add" })
        bookmarkUnknownIfAbsent({ epoch }, { known }, { known = true; true }, { actions += "show" }, { actions += "add" })
        assertTrue(actions.isEmpty())
    }
}
