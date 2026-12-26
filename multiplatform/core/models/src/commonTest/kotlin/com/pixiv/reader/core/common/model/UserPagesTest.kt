package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.shared.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UserPagesTest {
    @Test fun artistListsKeepTheirOwnWindowsAcrossFiltersAndLateResponses() = runTest {
        val late = CompletableDeferred<PageBatch<Work>>()
        val calls = mutableListOf<Pair<Query, String?>>()
        val artist = Creator(8, "artist")
        val image = Work(11, Kind.ILLUST, "image", artist)
        val manga = image.copy(kind = Kind.MANGA, pageCount = 3)
        val hidden = image.copy(id = 12, adult = true)
        var generation = 1
        fun session(id: Long): UserPages<Work> {
            val owner = generation
            return UserPages(
                this, id, viewer = 9, initialFilter = null, current = { owner == generation },
                fetch = { request, cursor ->
                    val query = request.query()
                    calls += query to cursor
                    assertEquals(request.list, query.userRequest(9)?.list)
                    when {
                        id == 7L -> late.await()
                        request.list == UserList.MANGA -> PageBatch(listOf(manga), null)
                        cursor != null -> PageBatch(listOf(image, image.copy(id = 13)), null)
                        else -> PageBatch(listOf(image, hidden), "more")
                    }
                },
            )
        }
        val illustrations = UserList.ILLUSTRATIONS
        val rules = FeedFilter(ContentFilterConfig(hideR18 = true))
        val old = session(7)
        old.filter(rules)
        old.select(illustrations)
        generation++
        val pages = session(artist.id)
        val opened = mutableListOf<Destination>()
        val actions = PageActions { opened += it }
        actions.openAuthor(artist, Kind.ILLUST)
        val listing = opened.single() as Destination.Listing
        assertTrue(listing.sameTarget(detailPage(artist.id, Kind.USER)))
        pages.select(requireNotNull(listing.query.artistList()))
        assertEquals(1, calls.size)
        pages.filter(rules)
        pages.select(illustrations)
        assertEquals(listOf(image), pages.loadedWorks())
        pages.filter(FeedFilter())
        assertEquals(listOf(image, hidden), pages.loadedWorks())
        pages.filter(rules)
        pages.cancel()
        pages.select(illustrations)
        assertEquals(2, calls.size)
        assertEquals(listing.query to null, calls.last())
        pages.more(illustrations)
        assertEquals(listing.query to "more", calls.last())
        late.complete(PageBatch(listOf(image.copy(creator = Creator(7, "old"))), null))
        yield()
        assertFalse(old.state(illustrations).value.busy)
        assertTrue(old.state(illustrations).value.items.isEmpty())
        assertEquals(listOf(11L, 13L), pages.loadedWorks().map { it.id })

        actions.openAuthor(artist, Kind.MANGA)
        val comics = opened.last() as Destination.Listing
        assertFalse(comics.sameTarget(listing))
        pages.select(requireNotNull(comics.query.artistList()))
        assertEquals(listing.query.copy(contentType = "manga"), calls.last().first)
        assertEquals(listOf(manga), pages.loadedWorks())
        pages.select(illustrations)
        assertEquals(listOf(11L, 13L), pages.loadedWorks().map { it.id })
        assertEquals(4, calls.size)
    }
}
