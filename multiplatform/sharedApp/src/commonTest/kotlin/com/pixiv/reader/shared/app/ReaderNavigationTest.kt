package com.pixiv.reader.shared.app

import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Query
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderNavigationTest {
    @Test fun changingChaptersReleasesReplacedSlotAndReturnsToOriginalListing() {
        val nav = ReaderNavigation(true)
        val listing = Destination.Listing(Query(Feed.SERIES, id = 7))
        nav.push(listing)
        val origin = nav.stack.single()
        nav.push(Destination.Reader(3))
        val first = nav.stack.last().position
        assertEquals(first, nav.push(Destination.Reader(4)))
        val second = nav.stack.last().position
        val previous = Destination.Reader(3, toEnd = true)
        assertEquals(second, nav.push(previous))
        assertNull(nav.push(previous))
        assertEquals(previous, nav.stack.last().target)
        nav.pop()
        assertEquals(origin, nav.stack.single())
    }

    @Test fun downloadedBookRemainsUnderAnOnlineVisit() {
        val nav = ReaderNavigation(true)
        val local = Destination.Reader(4, source = "EPUB:series")
        nav.push(local)
        assertNull(nav.push(Destination.Reader(5)))
        nav.pop()
        assertEquals(local, nav.stack.single().target)
    }
}
