package com.pixiv.reader.shared.app

import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.MainTab
import com.pixiv.reader.shared.BrowsePage
import com.pixiv.reader.shared.page
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ReaderNavigationTest {
    @Test fun artistWorksKeepTheirStackEntryThroughDetailAndViewer() {
        val nav = ReaderNavigation(true)
        val pages = PageActions { nav.push(it) }
        val artist = Creator(7, "artist")
        val work = Work(3, Kind.ILLUST, "image", artist)
        pages.openAuthor(artist, work.kind)
        val origin = nav.stack.single()
        val query = Query(Feed.USER_WORKS, id = artist.id, contentType = "illust")
        assertEquals(query, origin.listing?.query)
        assertEquals(BrowsePage.FEED, query.page(MainTab.FOLLOW))
        pages.openAuthor(artist, work.kind)
        pages.openWork(work)
        pages.openViewer(work)
        assertSame(origin.listing, nav.viewerListing(Destination.Viewer(work)))
        assertNull(nav.viewerListing(Destination.Viewer(work.copy(id = 4))))
        nav.pop()
        nav.pop()
        assertSame(origin, nav.stack.single())
        nav.pop()
        for (invalid in listOf(
            query.copy(id = 0), query.copy(privateOnly = true), query.copy(contentType = ""),
            query.copy(contentType = "unknown"), Query(Feed.HOME),
        )) {
            nav.push(Destination.Listing(invalid))
        }
        assertEquals(0, nav.stack.size)
        val guest = ReaderNavigation(false)
        guest.push(Destination.Listing(query))
        assertEquals(0, guest.stack.size)
    }

    @Test fun changingChaptersReleasesReplacedSlotAndReturnsToOriginalListing() {
        val nav = ReaderNavigation(true)
        val listing = Destination.Listing(Query(Feed.SERIES, id = 7))
        nav.push(listing)
        val origin = nav.stack.single()
        var released: Long? = null
        val pages = PageActions { released = nav.push(it) }
        pages.openReader(3)
        val first = nav.stack.last().position
        pages.replaceReader(4, toEnd = false, title = "chapter four")
        assertEquals(first, released)
        assertEquals(Destination.Reader(4, title = "chapter four"), nav.stack.last().target)
        val second = nav.stack.last().position
        val previous = Destination.Reader(3, toEnd = true)
        pages.replaceReader(3, toEnd = true)
        assertEquals(second, released)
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

    @Test fun discoveryRestoresItsSourceAndKeepsEmbeddedWatchlistOnTheNovelTab() {
        val nav = ReaderNavigation(true)
        nav.main.switchTo(MainTab.NOVEL)
        val watched = Query(Feed.WATCH_NOVELS)
        requireNotNull(nav.listing()).choose(watched)
        assertEquals(BrowsePage.FEED, watched.page(nav.main.tab))
        assertEquals(BrowsePage.WATCHLIST, watched.page())
        val search = Query(Feed.SEARCH_NOVELS, text = "fixture")
        nav.push(Destination.Listing(search))
        nav.push(Destination.Reader(7))
        nav.pop()
        assertEquals(search, nav.main.discovery)
        nav.pop()
        assertNull(nav.main.discovery)
        assertEquals(watched, nav.listing()?.query)
        nav.pop()
        assertEquals(MainTab.HOME, nav.main.tab)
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
