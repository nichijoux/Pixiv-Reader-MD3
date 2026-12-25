package com.pixiv.reader.shared.app

import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work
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

    @Test fun readerAndDetailsReuseTheirSourceAndRepeatedBackKeepsTheRoot() {
        val nav = ReaderNavigation(true)
        val novel = Destination.Detail(Work(12, Kind.NOVEL, "fixture", Creator(7, "")))
        nav.push(novel)
        val source = nav.stack.single()
        nav.push(Destination.Reader(12))
        val reading = nav.stack.last().position
        assertEquals(reading, nav.push(Destination.Detail(novel.work.copy(title = "updated"))))
        assertEquals(source, nav.stack.single())
        nav.pop()
        assertNull(nav.pop())
        assertNull(nav.pop())
        assertEquals("home_tab", nav.tab)
        assertEquals(0, nav.stack.size)
    }

    @Test fun previousReaderIsOnlyReusedForTheSameOnlineNovel() {
        val nav = ReaderNavigation(true)
        val novel = Destination.Detail(Work(12, Kind.NOVEL, "fixture", Creator(7, "")))
        nav.push(Destination.Reader(12, title = "start"))
        val source = nav.stack.single()
        nav.push(novel)
        val detail = nav.stack.last().position
        assertEquals(detail, nav.push(Destination.Reader(12)))
        assertEquals(source, nav.stack.single())
        nav.push(novel)
        assertNull(nav.push(Destination.Reader(13)))
        assertEquals(3, nav.stack.size)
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
