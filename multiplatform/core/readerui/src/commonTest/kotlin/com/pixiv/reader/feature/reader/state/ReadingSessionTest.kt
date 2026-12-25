package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.common.config.ReaderTypography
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
