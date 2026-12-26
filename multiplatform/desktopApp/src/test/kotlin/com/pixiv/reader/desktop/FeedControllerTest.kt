package com.pixiv.reader.desktop

import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.feature.follow.data.FollowRows
import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.feature.follow.data.FollowSource
import com.pixiv.reader.feature.follow.data.FollowType
import com.pixiv.reader.shared.*
import com.pixiv.reader.testing.FeedSamples
import com.pixiv.reader.testing.FeedSamples.Row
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

    private fun PageSnapshot<Work>.rankedKeys(): Map<String, Int> {
        assertEquals(items.size, ranks.size)
        val byKey = items.map(Work::key).zip(ranks).toMap()
        assertEquals(items.size, byKey.size)
        return byKey
    }

    private fun assertFeed(
        page: PageSnapshot<Work>,
        items: List<Work> = emptyList(),
        cursor: String? = null,
        error: Boolean = false,
        loaded: Boolean = true,
    ) {
        assertEquals(items, page.items)
        assertEquals(cursor, page.cursor)
        assertEquals(loaded, page.hasPage || page.failure != null)
        assertEquals(error, page.failure != null)
        assertFalse(page.busy)
        assertNull(page.header)
        assertTrue(page.ranks.isEmpty())
    }

    private fun List<Row>.works() = map {
        seed.copy(id = it.id, adult = it.adult, ai = it.ai, muted = it.muted,
            creator = seed.creator.copy(id = it.author), tags = it.tags)
    }

    @Test fun adjacentPageWaitsForSelectionAndEmptySuccessDoesNotReload() = scenario { library, delegate ->
        val requested = mutableListOf<Feed>()
        val source = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                requested += query.feed
                return if (query.feed == Feed.HOME) Page(listOf(seed), "next") else Page(emptyList())
            }
        }
        val first = FeedController(home, source, library, FeedFilter())
        val other = FeedController(Query(Feed.FOLLOWING), source, library, FeedFilter())
        first.select(true)
        other.select(false)
        assertEquals(listOf(Feed.HOME), requested)
        repeat(3) {
            other.select(true)
            first.select(true)
        }
        assertEquals(listOf(Feed.HOME, Feed.FOLLOWING), requested)
        other.select(true, refresh = true)
        assertEquals(listOf(Feed.HOME, Feed.FOLLOWING, Feed.FOLLOWING), requested)
        assertEquals("next", first.state.value.cursor)
    }

    @Test fun articleCursorRepetitionDoesNotDuplicateTheList() = scenario { _, delegate ->
        val requested = mutableListOf<String?>()
        val first = ArticlePreview(1, seed.title, seed.cover, null, null, null)
        val source = object : Catalog by delegate {
            override suspend fun articles(cursor: String?): PageBatch<ArticlePreview> {
                requested += cursor
                val items = if (cursor == null) listOf(first) else listOf(first, first.copy(id = 2))
                return PageBatch(items, "again")
            }
        }
        val feed = source.articleChannel()
        feed.load()
        repeat(3) { feed.load(more = true) }
        assertEquals(listOf(null, "again"), requested)
        assertEquals(listOf(1L, 2L), feed.pages.state.value.items.map { it.id })
        assertNull(feed.pages.state.value.cursor)
    }

    @Test fun mixedFollowOffsetsKeepEqualInstantsStableAcrossSources() = scenario { _, delegate ->
        val image = seed.copy(date = "2026-08-12T09:00:00+09:00")
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> = when (query.feed) {
                Feed.FOLLOWING -> Page(listOf(image, image.copy(id = 2, date = "")))
                Feed.NOVEL_FOLLOWING -> Page(listOf(
                    image.copy(kind = Kind.NOVEL, id = 3, date = "2026-08-12T00:00:00Z"),
                    image.copy(kind = Kind.NOVEL, id = 4, date = "2026-08-11T17:00:00.001-07:00"),
                    image.copy(kind = Kind.NOVEL, id = 5, date = ""),
                ))
                else -> error("多余的关注请求")
            }
        }
        val timeline = FollowRows<Work>().timeline(null, FeedFilter(), catalog)
        timeline.load()
        assertEquals(listOf(4L, 1L, 3L, 2L, 5L), timeline.state.value.items.map { it.id })
    }

    @Test fun authorTimelineSeparatesFailedPagesAndKeepsBothKindsOfTheSameId() = scenario { _, delegate ->
        val requests = mutableListOf<Pair<String, String?>>()
        val image = seed.copy(date = "2026-08-12T09:00:00+09:00")
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                assertEquals(8L, query.id)
                val part = if (query.feed == Feed.USER_NOVELS) "novel" else query.contentType.ifEmpty { "illust" }
                requests += part to cursor
                return when (part) {
                    "illust" -> Page(listOf(image, image.copy(id = 21, creator = Creator(9, "wrong"))))
                    "manga" -> Page(listOf(image.copy(kind = Kind.MANGA), image.copy(id = 2, kind = Kind.MANGA)))
                    else -> {
                        if (requests.count { it.first == "novel" } == 1) throw IOException()
                        val novel = image.copy(kind = Kind.NOVEL)
                        if (cursor == null) Page(listOf(novel), "next")
                        else Page(listOf(novel, novel.copy(id = 3, date = "")), "next")
                    }
                }
            }
        }
        val timeline = FollowRows<Work>().timeline(8L, FeedFilter(), catalog)
        timeline.load()
        assertEquals(setOf(FollowSource.NOVEL), timeline.state.value.failed)
        assertFalse(timeline.state.value.hasError(FollowType.ILLUST))
        timeline.load()
        assertEquals("next", timeline.state.value.cursors[FollowSource.NOVEL])
        repeat(3) { timeline.load() }
        assertEquals(listOf("ILLUST:1", "MANGA:2", "NOVEL:1", "NOVEL:3"), timeline.state.value.items.map { it.key })
        assertEquals(listOf(null, null, "next"), requests.filter { it.first == "novel" }.map { it.second })
        assertEquals(5, requests.size)
        assertFalse(timeline.state.value.hasMore(FollowType.ALL))
    }

    @Test fun missingRankSlotsStillCountAcrossPagesAndNeverReachCardKeys() = scenario { library, delegate ->
        val calls = mutableListOf<String?>()
        val source = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                calls += cursor
                val rows = if (cursor == null) FeedSamples.missingSlots else FeedSamples.missingTail
                val page = rankedWorks(rows, "a", { item, _ -> item }) { seed.copy(id = it.id) }
                assertTrue(page.items.all { it.id > 0 })
                return page
            }
        }
        val controller = FeedController(Query(Feed.ILLUST_RANK), source, library, FeedFilter())
        controller.load()
        assertEquals(3, controller.state.value.rankedKeys()[seed.copy(id = 41).key])
        repeat(2) { controller.load(more = true) }
        val page = controller.state.value
        assertEquals(listOf(null, "a"), calls)
        assertEquals(FeedSamples.missingIds, page.items.map { it.id })
        assertEquals(FeedSamples.missingRanks, page.rankedKeys().values.toList())
        assertEquals(9, page.rawCount)
        assertNull(page.cursor)
    }

    @Test fun sharedPagesKeepRawRanksAndTerminateCursorCycle() = scenario { library, delegate ->
        val requested = mutableListOf<String?>()
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                requested += cursor
                return when (cursor) {
                    null -> Page(FeedSamples.hidden.works(), "a")
                    "a" -> Page(FeedSamples.firstVisible.works(), "b")
                    "b" -> Page(FeedSamples.last.works(), "a")
                    else -> error("unexpected cursor")
                }
            }
        }
        val feed = FeedController(Query(Feed.ILLUST_RANK), catalog, library, ContentFilterConfig(true, true))
        feed.load()
        assertEquals("b", feed.state.value.cursor)
        repeat(4) { feed.load(more = true) }
        val page = feed.state.value
        assertEquals(FeedSamples.cursors, requested)
        assertEquals(FeedSamples.expected, page.items.map { it.id })
        assertEquals(FeedSamples.ranks, page.rankedKeys().values.toList())
        assertEquals(9, page.rawCount)
        assertNull(page.cursor)
    }

    @Test fun sharedEmptyPagesStopAtFourAndKeepCursorForManualRetry() = scenario { library, delegate ->
        val calls = mutableListOf<String?>()
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                calls += cursor
                return if (cursor == "4") Page(FeedSamples.refresh.works(), "4")
                else Page(FeedSamples.filtered.works(), calls.size.toString())
            }
        }
        val feed = FeedController(home, catalog, library, ContentFilterConfig(), setOf("cloud"), setOf(77))
        feed.load()
        assertEquals(listOf(null, "1", "2", "3"), calls)
        assertTrue(feed.state.value.items.isEmpty())
        assertEquals("4", feed.state.value.cursor)
        feed.load(more = true)
        assertEquals(FeedSamples.refresh.works(), feed.state.value.items)
        assertNull(feed.state.value.cursor)
    }

    @Test fun sharedLatePageDoesNotConsumeRefreshedCursor() = scenario { library, delegate ->
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var first = true
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                if (cursor == null) {
                    val rows = if (first) FeedSamples.firstVisible else FeedSamples.refresh
                    first = false
                    return Page(rows.works(), "a")
                }
                if (!started.isCompleted) {
                    started.complete(Unit)
                    release.await()
                    return Page(FeedSamples.last.works(), "b")
                }
                return Page(FeedSamples.firstVisible.works(), "a")
            }
        }
        val feed = FeedController(home, catalog, library, ContentFilterConfig(true, true))
        feed.load()
        val late = launch { feed.load(more = true) }
        started.await()
        feed.load()
        release.complete(Unit)
        late.join()
        assertEquals(FeedSamples.refresh.works(), feed.state.value.items)
        assertEquals("a", feed.state.value.cursor)
        feed.load(more = true)
        assertEquals(listOf(8L, 4L, 6L), feed.state.value.items.map { it.id })
        assertNull(feed.state.value.cursor)
    }

    @Test fun offlineRestoreUsesTheExactFilterBeforePublishingItems() = scenario { library, delegate ->
        var online = true
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                if (!online) throw IOException()
                return if (cursor == null) Page(FeedSamples.hidden.works(), "a")
                else Page(FeedSamples.firstVisible.works(), "a")
            }
        }
        val strict = ContentFilterConfig(true, true)
        FeedController(home, catalog, library, strict).load()
        online = false
        val same = FeedController(home, catalog, library, strict)
        same.load()
        assertEquals(listOf(4L, 6L), same.state.value.items.map { it.id })
        assertNull(same.state.value.cursor)
        assertTrue(same.state.value.failure != null)
        val changed = listOf(
            FeedController(home, catalog, library, strict.copy(hideR18 = false)),
            FeedController(home, catalog, library, strict.copy(hideAi = false)),
            FeedController(home, catalog, library, strict, mutedTags = setOf("cloud")),
            FeedController(home, catalog, library, strict, blockedUsers = setOf(77)),
        )
        for (feed in changed) {
            val seen = mutableListOf<Long>()
            val observer = launch(start = CoroutineStart.UNDISPATCHED) {
                feed.state.collect { state -> seen += state.items.map { it.id } }
            }
            feed.load()
            observer.cancelAndJoin()
            assertTrue(seen.isEmpty())
            assertFeed(feed.state.value, error = true)
        }
    }

    @Test fun novelLanguageChangeLeavesFollowAndWatchRetryIndependent() = scenario { library, delegate ->
        val old = Preferences(novelDefaultLanguage = 1)
        val updated = old.copy(novelDefaultLanguage = 2)
        val watch = Query(Feed.WATCH_NOVELS)
        val follow = Query(Feed.NOVEL_FOLLOWING, target = "public")
        for (q in listOf(follow, watch, home, Query(Feed.MANGA))) assertEquals(old.feedFilter(q), updated.feedFilter(q))
        assertNotEquals(old.feedFilter(Query(Feed.NOVELS)), updated.feedFilter(Query(Feed.NOVELS)))
        val calls = mutableListOf<Feed>()
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                calls += query.feed
                if (query == watch && calls.count { it == watch.feed } == 1) throw IOException()
                return Page(listOf(seed.copy(kind = if (query == watch) Kind.SERIES else Kind.NOVEL)), "next")
            }
        }
        val followed = FeedController(follow, catalog, library, old.feedFilter(follow))
        val watched = FeedController(watch, catalog, library, updated.feedFilter(watch))
        followed.select(true)
        watched.select(false)
        watched.select(true)
        assertTrue(watched.state.value.failure != null)
        followed.select(true)
        watched.select(true)
        assertFalse(watched.state.value.failure != null)
        assertEquals("next", followed.state.value.cursor)
        assertEquals(listOf(follow.feed, watch.feed, watch.feed), calls)
    }

    @Test fun changingNovelLanguageInvalidatesEvenStillVisibleRowsAndCursor() = scenario { library, delegate ->
        val query = Query(Feed.NOVELS)
        val book = seed.copy(kind = Kind.NOVEL, language = "ja")
        var online = true
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                if (!online) throw IOException()
                return Page(listOf(book, book.copy(id = 2, language = "zh")), "next")
            }
        }
        fun feed(language: NovelLanguageFilter) =
            FeedController(query, catalog, library, ContentFilterConfig(), language = language)
        feed(NovelLanguageFilter.JAPANESE).load()
        online = false
        val same = feed(NovelLanguageFilter.JAPANESE)
        same.load()
        assertFeed(same.state.value, listOf(book), "next", error = true)
        val relaxed = feed(NovelLanguageFilter.ALL)
        relaxed.load()
        assertFeed(relaxed.state.value, error = true)
    }

    @Test fun obsoleteControllerCannotReplaceTheNewRulesSnapshot() = scenario { library, delegate ->
        val delayed = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                if (!started.isCompleted) {
                    started.complete(Unit)
                    delayed.await()
                    return Page(listOf(seed.copy(ai = true)), "old")
                }
                return Page(listOf(seed), "new")
            }
        }
        val old = FeedController(home, catalog, library, ContentFilterConfig())
        val late = launch { old.load() }
        started.await()
        old.invalidate()
        val strict = FeedFilter(ContentFilterConfig(true, true))
        FeedController(home, catalog, library, strict).load()
        delayed.complete(Unit)
        late.join()
        assertFeed(old.state.value, loaded = false)
        assertEquals(Page(listOf(seed), "new"), library.restore(home, strict))
        assertNull(library.restore(home, FeedFilter()))
    }

    @Test fun invalidatingDuringSaveCannotEvictTheReplacementSnapshot() = scenario { library, delegate ->
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val slow = object : Library by library {
            override suspend fun snapshot(query: Query, content: Page<Work>, rules: FeedFilter) {
                entered.complete(Unit)
                release.await()
                library.snapshot(query, content, rules)
            }
        }
        var requests = 0
        val catalog = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?) = Page(listOf(seed), "page-${++requests}")
        }
        val old = FeedController(home, catalog, slow, FeedFilter())
        val saving = launch { old.load() }
        entered.await()
        old.invalidate()
        val strict = FeedFilter(ContentFilterConfig(true, true))
        FeedController(home, catalog, library, strict).load()
        release.complete(Unit)
        saving.join()
        assertEquals(Page(listOf(seed), "page-2"), library.restore(home, strict))
        assertNull(library.restore(home, FeedFilter()))
        old.load()
        assertEquals(2, requests)
        assertFeed(old.state.value, loaded = false)
    }

    private fun scenario(block: suspend CoroutineScope.(Library, Catalog) -> Unit) = runBlocking {
        val root = directory.root.toPath()
        DesktopNetwork(root) {}.connection.value.use { connection ->
            DesktopLibrary(root, 91).use { library ->
                withTimeout(8000) { block(library, connection.catalog) }
            }
        }
    }

    @Test fun rankingQueriesKeepBoardDateAndCursorWhenSwitchingBack() = scenario { library, delegate ->
        val day = Query(Feed.MANGA_RANK)
        val week = day.copy(sort = "week", date = "2024-02-29")
        assertEquals("day_manga", day.rankingQuery().mode)
        assertNotEquals(week.rankingQuery(), week.copy(feed = Feed.ILLUST_RANK).rankingQuery())
        assertNotEquals(week.rankingQuery(), week.copy(date = "").rankingQuery())
        assertTrue(runCatching { week.copy(feed = Feed.USER_RANK).rankingQuery() }.isFailure)
        val calls = mutableListOf<Pair<Query, String?>>()
        val source = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                calls += query to cursor
                return if (cursor == null) Page(listOf(seed), query.rankingQuery().mode)
                    else Page(listOf(seed, seed.copy(id = 4)))
            }
        }
        val first = FeedController(day, source, library, FeedFilter())
        val other = FeedController(week, source, library, FeedFilter())
        first.select(true)
        other.select(false)
        other.select(true)
        first.select(true)
        first.load(more = true)
        assertEquals(listOf(day to null, week to null, day to "day_manga"), calls)
        assertEquals("week", other.state.value.cursor)
        assertEquals(listOf(1, 3), first.state.value.rankedKeys().values.toList())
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
        assertEquals(mapOf(seed.key to 2), feed.state.value.rankedKeys())
        feed.load(more = true)
        val loaded = feed.state.value
        assertEquals(listOf(2, 5), loaded.rankedKeys().values.toList())
        feed.load()
        assertEquals(mapOf(seed.key to 2), feed.state.value.rankedKeys())
    }

    @Test fun filtersFillEmptyPagesDeduplicateAndStopCyclesAcrossCalls() = scenario { library, delegate ->
        library.save(Preferences(hideAi = true, mutedTags = listOf("Muted"), blockedUsers = listOf(11L)))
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
        library.save(Preferences(hideAdult = false))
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
        assertFeed(feed.state.value, listOf(seed))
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
        val dir = catalog.seriesDirectory(9, prefs.feedFilter(Query(Feed.SERIES)))
        assertTrue(dir.filtered)
        assertEquals(listOf(1L, 3L), dir.chapters.map { it.id })
        repeat = true
        assertTrue(runCatching { catalog.seriesDirectory(9, prefs.feedFilter(Query(Feed.SERIES))) }.isFailure)
    }

    @Test fun directoryCountsUnfilteredDistinctRowsAndRejectsOtherSeries() = scenario { _, delegate ->
        val header = seed.copy(id = 9, kind = Kind.SERIES, novelSeries = true, pageCount = 2)
        val one = seed.copy(kind = Kind.NOVEL, id = 13L, seriesId = 9L)
        val two = one.copy(id = 7, ai = true)
        var next = two
        var info = header
        val source = object : Catalog by delegate {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                assertEquals(Query(Feed.SERIES, id = 9), query)
                return if (cursor == null) Page(listOf(one), "tail", watched = true, series = info)
                else Page(listOf(one, next), watched = false)
            }
        }
        val prefs = Preferences(hideAi = true)
        val visible = source.seriesDirectory(9, prefs.feedFilter(Query(Feed.SERIES)))
        assertEquals(true, visible.watched)
        assertEquals(listOf(13L), visible.chapters.map(Chapter::id))
        assertFalse(visible.select(null, Chapter::id)!!.whole)
        val all = source.seriesDirectory(9, prefs.copy(hideAi = false).feedFilter(Query(Feed.SERIES)))
        assertEquals(listOf(13L, 7L), all.chapters.map(Chapter::id))
        assertTrue(all.select(null, Chapter::id)!!.whole)
        for (entry in listOf(one, two.copy(seriesId = 10), two.copy(kind = Kind.MANGA))) {
            next = entry
            assertTrue(runCatching { source.seriesDirectory(9, prefs.feedFilter(Query(Feed.SERIES))) }.isFailure)
        }
        next = two
        info = header.copy(novelSeries = false)
        assertTrue(runCatching { source.seriesDirectory(9, prefs.feedFilter(Query(Feed.SERIES))) }.isFailure)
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
        assertFeed(feed.state.value, loaded = false)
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
        assertFeed(offline.state.value, listOf(seed), "saved", error = true)
        connected = true
        val broken = object : Library by library {
            override suspend fun restore(query: Query, rules: FeedFilter): Page<Work> = throw IOException()
            override suspend fun snapshot(query: Query, content: Page<Work>, rules: FeedFilter): Unit = throw IOException()
        }
        val online = FeedController(home, catalog, broken, ContentFilterConfig())
        online.load()
        assertFeed(online.state.value, listOf(seed.copy(id = 22)))
    }
}
