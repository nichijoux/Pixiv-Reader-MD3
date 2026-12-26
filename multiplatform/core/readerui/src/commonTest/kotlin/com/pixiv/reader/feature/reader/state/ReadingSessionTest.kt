package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.common.config.ReaderTypography
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.translate.TranslationClient
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.ReadingPlace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingSessionTest {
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
            translator = object : TranslationClient {
                override val settings = MutableStateFlow(TranslationSettings())
                override fun language(settings: TranslationSettings) = "zh"
                override fun host(settings: TranslationSettings): String? = null
                override fun browserUrl(text: String, language: String) = error("offline")
                override suspend fun translate(text: String, language: String, approved: TranslationSettings?) = error("offline")
            },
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
