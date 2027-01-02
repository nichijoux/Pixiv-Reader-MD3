package com.pixiv.reader.feature.reader.state

import androidx.compose.ui.input.key.Key
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.config.ReaderEdit
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.common.config.ReaderTypography
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.novel.ChapterDirectory
import com.pixiv.reader.core.network.novel.SeriesContents
import com.pixiv.reader.core.network.translate.TranslationClient
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.feature.reader.ui.handleBoundaryKey
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.ReadingPlace
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingSessionTest {
    private val translator = object : TranslationClient {
        override val settings = MutableStateFlow(TranslationSettings())
        override fun language(settings: TranslationSettings) = "zh"
        override fun host(settings: TranslationSettings): String? = null
        override fun browserUrl(text: String, language: String) = error("offline")
        override suspend fun translate(text: String, language: String, approved: TranslationSettings?) = error("offline")
    }

    @Test fun onlineOpeningWithDelayedMarker() = runTest {
        val text = "清晨的海岸和灯塔。".repeat(1000)
        val document = NovelDocument(listOf(NovelBlock.Paragraph(text, endChar = text.length)), text)
        val work = Work(71, Kind.NOVEL, "潮", Creator(37, "Sora"), pageCount = 10)
        val book = Book(work.title, work.creator.name, document, work = work)
        for (round in 1..5) for (mode in listOf("remote", "missing", "local", "end", "desktop")) {
            val start = testScheduler.currentTime
            var requests = 0
            var markerStarted = -1L
            val session = ReaderSession(
                parent = this, novelId = work.id, offline = false, current = { true },
                read = { delay(200); book },
                directory = { error("非系列") }, chapter = { _: Unit -> error("非系列") },
                filters = flowOf(FeedFilter()),
                restore = {
                    delay(5)
                    if (mode == "local" || mode == "end") ReadingPlace(work.id, "", 700, work.title) else null
                },
                stage = { _, _ -> error("未翻页") }, writeScope = this,
                marker = ReaderMarkerSync(this) { error("未翻页") },
                lookupMarker = {
                    requests++
                    markerStarted = testScheduler.currentTime - start
                    delay(400)
                    if (mode == "missing") null else 4
                },
                restoreMarkerPosition = mode != "desktop", markResult = { error("未编辑") },
                translator = translator, converter = ReaderDocumentConverter { original, _, _ -> original },
                preferences = flowOf(ReaderPrefsState()), persist = {},
            )
            try {
                session.load(atEnd = mode == "end")
                assertTrue(session.state.first { it != ReaderLoadState.Loading } is ReaderLoadState.Ready)
                val ready = testScheduler.currentTime - start
                val initial = session.progress.offset
                assertEquals(205L, ready)
                if (mode == "remote") {
                    assertEquals(0, initial)
                    session.reportPosition(0, false, false)
                    session.flush()
                }
                advanceUntilIdle()
                assertEquals(1, requests)
                val expected = when (mode) {
                    "local" -> 700
                    "end" -> text.length
                    "remote" -> estimateCharFromOfficialPage(4, text.length, 10)
                    else -> 0
                }
                assertEquals(expected, session.progress.offset)
                assertEquals(expected.takeIf { mode == "remote" }, session.markerJump.value)
                if (mode != "remote") assertEquals(expected, initial)
                println("OPEN round=$round mode=$mode readyMs=$ready markerStartMs=$markerStarted first=$initial final=$expected")
            } finally {
                session.close()
            }
        }
    }

    @Test fun failedSeriesLookupCanRecoverOnFilterChangeAndKeepChapterOrder() = runTest {
        val rules = MutableStateFlow(FeedFilter())
        val document = NovelDocument.fromBlocks(listOf(
            NovelBlock.Heading("题"), NovelBlock.Heading("节"), NovelBlock.Paragraph("海".repeat(500)),
        ))
        val book = Book("潮", "Sora", document, seriesId = 9)
        val orders = mutableListOf<Int>()
        val errors = mutableListOf<String?>()
        var requests = 0
        val session = ReaderSession(
            parent = this, novelId = 71, offline = false, current = { true }, read = { book },
            directory = { id ->
                ChapterDirectory<Long>({ it }, { filter, chapter -> chapter !in filter.blockedUsers }) {
                    if (++requests == 1) error("offline")
                    SeriesContents(listOf(60L, 70L, 71L, 72L), filtered = false)
                }.apply { reset(id) }
            },
            chapter = { ReaderTocItem(it.toString(), it) }, filters = rules, restore = { null },
            stage = { place, _ -> { orders += place.chapterOrder } }, writeScope = this,
            marker = ReaderMarkerSync(this) { error("未标记") }, lookupMarker = { null }, markResult = {},
            translator = translator, converter = ReaderDocumentConverter { original, _, _ -> original },
            preferences = flowOf(ReaderPrefsState()), persist = {}, onFailure = { errors += it.message },
        )
        try {
            session.load()
            advanceUntilIdle()
            assertEquals("offline", errors.single())
            assertEquals(listOf("题", "节"), session.toc.value.map { it.title })
            assertEquals(0, session.tocIndex.value)
            session.reportPosition(2, false, true)
            runCurrent()
            assertEquals(1, session.tocIndex.value)
            assertTrue(orders.isEmpty())
            assertFalse(session.tocLoading.value)
            rules.value = FeedFilter(blockedUsers = setOf(60L))
            advanceUntilIdle()
            assertEquals(listOf(70L, 71L, 72L), session.toc.value.map { it.novelId })
            assertEquals(1, session.tocIndex.value)
            session.reportPosition(100, false, false)
            advanceUntilIdle()
            rules.value = FeedFilter()
            advanceUntilIdle()
            assertEquals(2, session.tocIndex.value)
            session.reportPosition(200, false, false)
            advanceUntilIdle()
            assertEquals(listOf(2, 3), orders)
            assertEquals(2, requests)
        } finally {
            session.close()
        }
    }

    private fun TestScope.sessionWithDelayedMarker(
        writes: MutableList<Int?>,
        settings: MutableStateFlow<ReaderPrefsState> = MutableStateFlow(ReaderPrefsState()),
        persist: (ReaderEdit) -> Unit = {},
        converter: ReaderDocumentConverter = ReaderDocumentConverter { original, _, _ -> original },
        failure: (Throwable) -> Unit = {},
        connected: () -> Boolean,
    ): ReaderSession<Unit> {
        val work = Work(71, Kind.NOVEL, "潮", Creator(37, "Sora"), pageCount = 10)
        val text = "海".repeat(1000)
        val document = NovelDocument(listOf(NovelBlock.Paragraph(text, endChar = text.length)), text)
        return ReaderSession(
            parent = this, novelId = work.id, offline = false, current = connected,
            read = { Book(work.title, work.creator.name, document, work = work) },
            directory = { error("非系列") }, chapter = { error("非系列") },
            filters = flowOf(FeedFilter()), restore = { null }, stage = { _, _ -> {} }, writeScope = this,
            marker = ReaderMarkerSync(this) { writes.add(it) },
            lookupMarker = { delay(100); 4 }, markResult = { error("未编辑") },
            translator = translator, converter = converter, onFailure = failure,
            preferences = settings, persist = persist,
        )
    }

    @Test fun aFailedConversionKeepsTheOriginalAndCanRetryWithoutReopening() = runTest {
        val settings = MutableStateFlow(ReaderPrefsState(chineseConvert = 1))
        val failed = CompletableDeferred<Throwable>()
        val converted = "陆".repeat(1000)
        val session = sessionWithDelayedMarker(mutableListOf(), settings, converter = ReaderDocumentConverter { source, mode, _ ->
            if (mode == 1) error("dictionary")
            source.copy(blocks = listOf(NovelBlock.Paragraph(converted, 0, converted.length)))
        }, failure = { failed.complete(it) }) { true }
        try {
            session.load()
            val problem = withContext(Dispatchers.Default) { withTimeout(5_000) { failed.await() } }
            assertEquals("dictionary", problem.message)
            assertEquals(session.book?.document, session.display.value)
            settings.value = settings.value.copy(chineseConvert = 2)
            val result = withContext(Dispatchers.Default) {
                withTimeout(5_000) { session.display.first { it?.blocks?.single()?.text == converted } }
            }
            assertEquals("海".repeat(1000), result?.fullText)
        } finally {
            session.close()
        }
    }

    @Test fun slidersPreviewEveryValueAndSaveOnceOnFinishOrExit() = runTest {
        val saved = MutableStateFlow(ReaderPrefsState())
        var writes = 0
        val session = sessionWithDelayedMarker(mutableListOf(), saved, {
            writes++
            saved.value = it.apply(saved.value)
        }) { true }
        runCurrent()
        repeat(20) { step ->
            val weight = 400 + step
            session.previewSlider(ReaderPrefsState::fontWeight) { it.copy(fontWeight = weight) }
            assertEquals(weight, session.prefs.value.fontWeight)
        }
        assertEquals(0, writes)
        saved.value = saved.value.copy(fontSize = 24f)
        runCurrent()
        assertEquals(419, session.prefs.value.fontWeight)
        session.finishSliders()
        session.finishSliders()
        assertEquals(1, writes)
        assertEquals(419, saved.value.fontWeight)
        assertEquals(24f, saved.value.fontSize)
        session.previewSlider(ReaderPrefsState::brightness) { it.withBrightness(0.35f) }
        session.flush()
        session.close()
        assertEquals(2, writes)
        assertEquals(0.35f, saved.value.manualBrightness)
    }

    @Test fun homeAndEndOverridePendingMarker() = runTest {
        for ((key, expected) in listOf(Key.MoveHome to 0, Key.MoveEnd to 1000)) {
            val writes = mutableListOf<Int?>()
            val session = sessionWithDelayedMarker(writes) { true }
            try {
                session.load()
                runCurrent()
                val length = checkNotNull(session.book).document.textLength
                assertEquals(ReaderMarkerLookupState.CHECKING, session.lookup.value)
                var target: Int? = null
                assertTrue(session.handleBoundaryKey(key, length) { target = it })
                assertEquals(expected, target)
                session.reportPosition(checkNotNull(target), atEnd = target == length, scrolling = false)
                advanceUntilIdle()
                assertEquals(ReaderMarkerLookupState.READY, session.lookup.value)
                assertNull(session.markerJump.value)
                assertEquals(expected, session.progress.visibleOffset.value)
                assertEquals(listOf<Int?>(if (key == Key.MoveHome) 1 else 10), writes)
            } finally {
                session.close()
            }
        }
    }

    @Test fun lateMarkerRespectsSmallScrollNavigationDisconnectAndClose() = runTest {
        for (mode in listOf("scroll", "turn", "navigate", "disconnect", "close", "restore")) {
            var connected = true
            val writes = mutableListOf<Int?>()
            val session = sessionWithDelayedMarker(writes) { connected }
            session.load()
            runCurrent()
            when (mode) {
                "scroll" -> session.reportPosition(7, false, true)
                "turn" -> session.reportPosition(600, false, false)
                "navigate" -> session.userNavigated()
                "disconnect" -> connected = false
                "close" -> session.close()
                "restore" -> assertFalse(session.handleBoundaryKey(Key.Tab, session.book?.document?.textLength) { error("未跳转") })
            }
            advanceUntilIdle()
            if (mode == "restore") {
                assertEquals(300, session.markerJump.value)
                session.reportPosition(300, false, false)
                advanceUntilIdle()
            }
            assertNull(session.markerJump.value)
            val expected = when (mode) { "scroll" -> 7; "turn" -> 600; "restore" -> 300; else -> 0 }
            assertEquals(expected, session.progress.visibleOffset.value)
            assertEquals(if (mode == "turn") listOf<Int?>(7) else emptyList(), writes)
            session.close()
        }
    }

    @Test fun localRetryDebouncesBackwardReadingAndNeverTouchesTheNetwork() = runTest {
        val text = NovelDocument(listOf(NovelBlock.Heading("第二章", startChar = 700)), "文".repeat(900))
        var opened = 0
        var restores = 0
        val saved = mutableListOf<ReadingPlace>()
        val session = ReaderSession(
            parent = this, novelId = 0, offline = true, current = { true },
            read = {
                opened++
                Book("同名", "", text, sourceKey = "left/book.txt")
            },
            directory = { error("offline") },
            chapter = { _: Unit -> error("offline") },
            filters = flowOf(FeedFilter()),
            restore = {
                if (restores++ == 0) error("retry")
                ReadingPlace(0, it.sourceKey, 700, it.title)
            },
            stage = { place, _ -> { saved += place } },
            writeScope = this,
            marker = ReaderMarkerSync(this) { error("offline") },
            lookupMarker = { error("offline") },
            markResult = { error("offline") },
            translator = translator,
            converter = ReaderDocumentConverter { original, _, _ -> original },
            preferences = flowOf(ReaderPrefsState()), persist = {},
        )
        session.load()
        runCurrent()
        assertTrue(session.state.value is ReaderLoadState.Error)
        session.flush()
        session.load()
        runCurrent()
        assertEquals(1, opened)
        assertEquals(700, session.progress.restoreOffset)
        session.reportPosition(750, false, false)
        advanceTimeBy(500)
        session.reportPosition(5, false, false)
        advanceTimeBy(500)
        assertTrue(saved.isEmpty())
        session.flush()
        session.close()
        session.reportPosition(800, false, false)
        advanceUntilIdle()
        assertEquals(5, saved.single().offset)
        assertEquals("left/book.txt", saved.single().sourceKey)
        assertEquals(5, session.progress.restoreOffset)
    }

    @Test fun displayLimitsAndMissingFontsNeverChangeStoredValues() {
        val saved = ReaderPrefsState(
            fontSize = 30f, fontFamily = "custom", lineHeight = 2f, customFontPath = "font",
            brightness = Float.NaN, letterSpacing = Float.NEGATIVE_INFINITY, followSystem = true,
        )
        val displayed = saved.forDisplay(customAvailable = false)
        assertEquals(24f, displayed.fontSize)
        assertEquals(1f, displayed.lineHeight)
        assertEquals(1f, displayed.brightness)
        assertEquals(0f, displayed.letterSpacing)
        assertEquals("serif", displayed.fontFamily)
        assertEquals("", displayed.customFontPath)
        assertEquals("custom", saved.forDisplay(true).fontFamily)
        assertEquals(ReaderThemeMode.NIGHT, displayed.effectiveTheme(true))
        assertEquals(ReaderThemeMode.PAPER, displayed.effectiveTheme(false))
        assertEquals(30f, saved.fontSize)
        assertEquals(2f, saved.lineHeight)
        assertEquals(.4f, ReaderTypography.lineSpacing(2f, legacyMultiplier = true), .0001f)
        assertTrue(saved.showChineseConvert("zh"))
        assertTrue(!saved.copy(appLanguage = "ja").showChineseConvert("zh"))
    }

    @Test fun anchorsStayInOriginalTextAndPageEdgesSkipHeadings() {
        val document = NovelDocument(listOf(
            NovelBlock.Heading("   ", startChar = 1),
            NovelBlock.Heading(" 上 ", startChar = 5),
            NovelBlock.Heading("下", startChar = 700),
        ), "文".repeat(701))
        val headings = document.documentHeadings()
        assertEquals("上", headings.adjacentChapter(-1, 1)?.title)
        assertEquals(5, headings.adjacentChapter(1, -1)?.charOffset)
        assertNull(headings.adjacentChapter(1, -1, pageEdge = true))
        assertEquals(1, headings.headingIndexAt(700))
        assertNull(headings.adjacentChapter(1, 1))
        val chapters = listOf(ReaderTocItem("甲", 41), ReaderTocItem("乙", 42))
        assertNull(chapters.adjacentChapter(-1, 1))
        assertNull(chapters.adjacentChapter(0, -1))
        assertEquals(41L, chapters.adjacentChapter(1, -1, pageEdge = true)?.novelId)
        assertNull(chapters.adjacentChapter(1, 1))
    }

    @Test fun searchOnlyNavigatesWhileItsDocumentIsOpen() = runTest {
        var source = NovelDocument(emptyList(), "甲乙甲")
        val search = ReaderSearchSession(this, StandardTestDispatcher(testScheduler)) { source }
        search.search("甲")
        advanceUntilIdle()
        assertEquals(0, search.state.value.offset)
        search.move(1)
        assertEquals(2, search.state.value.offset)
        search.search("乙")
        advanceTimeBy(100)
        source = source.copy()
        advanceUntilIdle()
        assertNull(search.state.value.offset)
        search.search("甲")
        search.close()
        advanceUntilIdle()
        assertEquals(ReaderSearchState(), search.state.value)
    }

    @Test fun closingFlushesOnceAndDropsLaterRestoreAndManualRequests() = runTest {
        val calls = mutableListOf<Int?>()
        val sync = ReaderMarkerSync(this) { calls.add(it) }
        sync.restore(1)
        sync.schedule(2)
        sync.close()
        sync.close()
        sync.restore(3)
        sync.schedule(4)
        assertFailsWith<CancellationException> { sync.set(5) }
        advanceUntilIdle()
        assertEquals(listOf<Int?>(2), calls)
    }

    @Test fun localBooksAndExpiredConnectionsNeverPublishPendingMarkers() = runTest {
        val calls = mutableListOf<Int?>()
        val gate = Mutex(locked = true)
        var online = false
        val sync = ReaderMarkerSync(this, gate, current = { online }) { calls.add(it) }
        sync.restore(1)
        sync.schedule(2)
        assertFailsWith<CancellationException> { sync.set(1) }
        assertEquals(ToggleUiState.OFF, sync.state.value)
        online = true
        sync.restore(1)
        sync.schedule(3)
        sync.close()
        runCurrent()
        online = false
        gate.unlock()
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
    }

    @Test fun failedAutomaticMarkerIsRetriedOnlyAfterAnotherMove() = runTest {
        var attempts = 0
        val sync = ReaderMarkerSync(this) {
            if (++attempts == 1) error("offline")
            assertEquals(2, it)
        }
        sync.restore(1)
        sync.schedule(2)
        advanceUntilIdle()
        assertEquals(1, attempts)
        sync.schedule(2)
        advanceUntilIdle()
        sync.schedule(2)
        advanceUntilIdle()
        assertEquals(2, attempts)
    }
}
