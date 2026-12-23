package com.pixiv.reader.desktop

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class FeedControllerTest {
    @get:Rule val directory = TemporaryFolder()
    private val home = Query(Feed.HOME)
    private val seed = Work(1, Kind.ILLUST, "forest", Creator(8, "artist"), width = 480, height = 720)

    private fun scenario(block: suspend CoroutineScope.(Library, Catalog) -> Unit) = runBlocking {
        val root = directory.root.toPath()
        DesktopNetwork(root) {}.connection.value.use { connection ->
            DesktopLibrary(root, 91).use { library ->
                withTimeout(8000) { block(library, connection.catalog) }
            }
        }
    }

    @Test fun rankingKeepsSourcePositionsThroughFilteringPagingAndRefresh() = scenario { library, delegate ->
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?) = when (cursor) {
                null -> Page(listOf(seed.copy(id = 2, adult = true), seed, seed.copy(id = 3, ai = true)), "b")
                "b" -> Page(listOf(seed.copy(id = 4, creator = Creator(11, "")), seed.copy(id = 5)))
                else -> error("unexpected page")
            }
        }
        val feed = FeedController(Query(Feed.ILLUST_RANK), catalog, library, ContentFilterConfig(true, true),
            blockedUsers = setOf(11L))
        feed.load()
        assertEquals(mapOf(seed.key to 2), feed.state.value.ranks)
        feed.load(more = true)
        val loaded = feed.state.value
        assertEquals(listOf(2, 5), loaded.items.map { loaded.ranks[it.key] })
        feed.load()
        assertEquals(mapOf(seed.key to 2), feed.state.value.ranks)
    }

    @Test fun filtersFillEmptyPagesDeduplicateAndStopCyclesAcrossCalls() = scenario { library, delegate ->
        val requested = mutableListOf<String?>()
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                requested += cursor
                return when (cursor) {
                    null -> Page(listOf(seed.copy(adult = true), seed.copy(ai = true)), "a")
                    "a" -> Page(listOf(seed.copy(tags = listOf("Muted")), seed.copy(creator = Creator(11, ""))), "b")
                    "b" -> Page(listOf(seed, seed), "c")
                    "c" -> Page(listOf(seed, seed.copy(id = 2)), "d")
                    "d" -> Page(listOf(seed.copy(id = 3)), "c")
                    else -> error("unexpected page")
                }
            }
        }
        val feed = FeedController(home, catalog, library, ContentFilterConfig(true, true), setOf("muted"), setOf(11L))
        feed.load()
        assertEquals(listOf(seed), feed.state.value.items)
        assertEquals("c", feed.state.value.cursor)
        repeat(4) { feed.load(more = true) }
        assertEquals(listOf(1L, 2L, 3L), feed.state.value.items.map { it.id })
        assertNull(feed.state.value.cursor)
        assertEquals(listOf(null, "a", "b", "c", "d"), requested)
        assertEquals(Page(listOf(seed), "c"), library.restore(home))
    }

    @Test fun oldRequestCannotOverrideRefreshOrItsLoadingState() = scenario { library, delegate ->
        val started = CompletableDeferred<Unit>()
        val stale = CompletableDeferred<Unit>()
        var calls = 0
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                if (++calls == 1) {
                    started.complete(Unit)
                    stale.await()
                    return Page(listOf(seed.copy(id = 8)))
                }
                return Page(listOf(seed))
            }
        }
        val feed = FeedController(home, catalog, library, ContentFilterConfig())
        val first = launch { feed.load() }
        started.await()
        feed.load()
        stale.complete(Unit)
        first.join()
        assertEquals(FeedState(listOf(seed), loaded = true), feed.state.value)
        assertEquals(listOf(seed), library.restore(home)?.items)
    }

    @Test fun seriesDirectoryHonorsFiltersAndRejectsRepeatedPages() = scenario { _, delegate ->
        var repeat = false
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                val book = seed.copy(kind = Kind.NOVEL, seriesId = 9)
                return if (cursor == null) Page(listOf(book, book.copy(id = 2, ai = true)), "more")
                else Page(listOf(book, book.copy(id = 3), book.copy(id = 4, tags = listOf("blocked"))),
                    "more".takeIf { repeat })
            }
        }
        val prefs = Preferences(hideAi = true, mutedTags = listOf("Blocked"))
        val dir = catalog.seriesDirectory(9, prefs)
        assertTrue(dir.filtered)
        assertEquals(listOf(1L, 3L), dir.chapters.map { it.id })
        repeat = true
        assertTrue(runCatching { catalog.seriesDirectory(9, prefs) }.isFailure)
    }

    @Test fun cancelledLoadResetsBusyAndDoesNotReportFailure() = scenario { library, delegate ->
        val started = CompletableDeferred<Unit>()
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        val feed = FeedController(home, catalog, library, ContentFilterConfig())
        val load = launch { feed.load() }
        started.await()
        assertTrue(feed.state.value.busy)
        load.cancelAndJoin()
        assertEquals(FeedState(), feed.state.value)
    }

    @Test fun offlineSnapshotRetainsGeometryAndBadCacheDoesNotBlockNetwork() = scenario { library, delegate ->
        library.snapshot(home, Page(listOf(seed, seed.copy(id = 7, adult = true)), "saved"))
        var connected = false
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                if (!connected) throw IOException()
                return Page(listOf(seed.copy(id = 22)))
            }
        }
        val offline = FeedController(home, catalog, library, ContentFilterConfig(hideR18 = true))
        offline.load()
        assertEquals(FeedState(listOf(seed), "saved", error = true, loaded = true), offline.state.value)
        connected = true
        val broken = object : Library by library {
            override suspend fun restore(query: Query): Page<Work> = throw IOException()
            override suspend fun snapshot(query: Query, content: Page<Work>): Unit = throw IOException()
        }
        val online = FeedController(home, catalog, broken, ContentFilterConfig())
        online.load()
        assertEquals(FeedState(listOf(seed.copy(id = 22)), loaded = true), online.state.value)
    }
}
