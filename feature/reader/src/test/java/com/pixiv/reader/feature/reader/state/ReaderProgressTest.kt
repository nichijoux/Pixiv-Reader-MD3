package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.novel.model.NovelDocument
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderProgressTest {
    @Test fun partialProgressFollowsOpenedTextAcrossReexports() {
        val prefix = "文".repeat(4095) + "📚"
        fun key(end: String) = localProgressKey("TXT", "partial", NovelDocument(emptyList(), prefix + end))
        val first = key("甲")
        assertEquals(first, key("甲"))
        assertFalse(first == key("乙"))
        assertFalse(first == "TXT:partial")
        assertFalse(localProgressKey("TXT", "partial", document) == localProgressKey("EPUB", "partial", document))
        assertEquals("TXT:", localProgressKey("TXT", "", document))
        assertEquals("TXT:series", localProgressKey("TXT", "series", document))
        assertEquals("TXT:partial_123", localProgressKey("TXT", "partial_123", document))
        assertEquals("TXT:partial_123", localProgressKey("TXT", "partial_123", NovelDocument.EMPTY))
    }

    private val document = NovelDocument(emptyList(), "文".repeat(1_000))

    @Test fun inDocumentHeadingsFollowShortScrollAndExcludeSeries() {
        val toc = listOf(ReaderTocItem("甲", charOffset = 5), ReaderTocItem("乙", charOffset = 30))
        val progress = ReaderProgress()
        assertEquals(-1, toc.headingIndexAt(0))
        progress.update(document, 10, atEnd = false)
        assertEquals(0, toc.headingIndexAt(progress.visibleOffset.value))
        assertFalse(progress.update(document, 30, atEnd = false, scrolling = true))
        assertEquals(1, toc.headingIndexAt(progress.visibleOffset.value))
        assertEquals(10, progress.offset)
        assertEquals(1, toc.headingIndexAt(999))
        assertEquals(-1, listOf(ReaderTocItem("分册", novelId = 7)).headingIndexAt(999))
    }

    @Test fun reopenedDocumentsUseTheirContentAndNotAFileNameOrNovelId() {
        val first = documentFingerprint(document)
        assertEquals(first, documentFingerprint(document.copy()))
        assertFalse(first == documentFingerprint(NovelDocument(emptyList(), "换了一篇正文")))
        val progress = ReaderProgress()
        progress.update(document, 430, atEnd = false)
        val reopened = ReaderProgress()
        reopened.update(document, progress.restoreOffset, atEnd = false)
        assertEquals(430, reopened.restoreOffset)
    }

    @Test fun finalSpreadKeepsAnchorAndMarksComplete() {
        val progress = ReaderProgress()
        progress.update(document, 800, atEnd = true)
        assertEquals(800, progress.offset)
        assertEquals(1_000, progress.restoreOffset)
        assertEquals(100, progress.percentage.value)
        progress.update(document, 600, atEnd = false)
        assertEquals(60, progress.percentage.value)
        assertEquals(600, progress.restoreOffset)
        progress.update(document, 0, atEnd = true)
        assertEquals(100, progress.percentage.value)
    }

    @Test fun reachingAndLeavingBottomByLessThanFiftyCharsUpdatesProgress() {
        val progress = ReaderProgress()
        progress.update(document, 810, atEnd = false)
        assertFalse(progress.update(document, 815, atEnd = false, scrolling = true))
        assertTrue(progress.update(document, 815, atEnd = true, scrolling = true))
        assertEquals(100, progress.percentage.value)
        assertTrue(progress.update(document, 815, atEnd = false, scrolling = true))
        assertEquals(81, progress.percentage.value)
    }

    @Test fun completedScrollResumesAtBottomAfterLayoutChanges() {
        val progress = ReaderProgress()
        progress.update(document, 812, atEnd = true, scrolling = true)
        val reopened = ReaderProgress()
        reopened.update(document, progress.offset, atEnd = progress.percentage.value == 100)
        assertEquals(812, reopened.offset)
        assertEquals(document.textLength, reopened.restoreOffset)
    }

    @Test fun removalCancelsDebounceAndIgnoresLateLookup() = runTest {
        val calls = mutableListOf<Int?>()
        val sync = ReaderMarkerSync(this) { calls.add(it) }
        sync.restore(1)
        sync.schedule(2)
        advanceTimeBy(1_000)
        sync.state.value = ToggleUiState.TURNING_OFF
        sync.set(null)
        sync.state.value = ToggleUiState.OFF
        sync.restore(1)
        sync.schedule(3)
        advanceUntilIdle()
        assertEquals(ToggleUiState.OFF, sync.state.value)
        assertEquals(listOf<Int?>(null), calls)
    }

    @Test fun removalWaitsForStartedUpdate() = runTest {
        val calls = mutableListOf<Int?>()
        val allowUpdate = CompletableDeferred<Unit>()
        val sync = ReaderMarkerSync(this) { page ->
            if (page != null) allowUpdate.await()
            calls.add(page)
        }
        sync.restore(1)
        sync.schedule(2)
        advanceTimeBy(3_001)
        sync.state.value = ToggleUiState.TURNING_OFF
        launch { sync.set(null) }
        runCurrent()
        assertTrue(calls.isEmpty())
        allowUpdate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(2, null), calls)
    }

    @Test fun firstRealMoveSyncsButRestorationDoesNot() = runTest {
        val calls = mutableListOf<Int?>()
        val sync = ReaderMarkerSync(this) { calls.add(it) }
        sync.restore(1)
        sync.schedule(2, userInitiated = false)
        advanceUntilIdle()
        assertTrue(calls.isEmpty())

        sync.schedule(3, userInitiated = true)
        advanceUntilIdle()
        assertEquals(listOf(3), calls)
    }

    @Test fun moveDuringLookupIsUsedOnlyWhenExistingMarkerIsConfirmed() = runTest {
        val calls = mutableListOf<Int?>()
        val sync = ReaderMarkerSync(this) { calls.add(it) }
        sync.schedule(2)
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
        sync.restore(null)
        advanceUntilIdle()
        assertTrue(calls.isEmpty())

        sync.restore(1)
        advanceUntilIdle()
        assertEquals(listOf(2), calls)
    }

    @Test fun exitFlushesLatestPageWithoutWaitingForDebounce() = runTest {
        val calls = mutableListOf<Int?>()
        val sync = ReaderMarkerSync(this) { calls.add(it) }
        sync.restore(1)
        sync.schedule(2)
        advanceTimeBy(100)
        sync.schedule(3)

        sync.flush()
        runCurrent()
        assertEquals(listOf(3), calls)
        advanceUntilIdle()
        assertEquals(listOf(3), calls)
    }

    @Test fun exitWaitsForStartedUpdateAndFlushesOnlyOnce() = runTest {
        val calls = mutableListOf<Int?>()
        val allowFirst = CompletableDeferred<Unit>()
        val sync = ReaderMarkerSync(this) { page ->
            if (page == 2) allowFirst.await()
            calls.add(page)
        }
        sync.restore(1)
        sync.schedule(2)
        advanceTimeBy(3_001)
        sync.schedule(3)
        sync.flush()
        sync.flush()
        runCurrent()
        assertTrue(calls.isEmpty())

        allowFirst.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(2, 3), calls)
    }

    @Test fun onlyEnabledMarkersSyncAndOnlyLatestChangedPageIsSent() = runTest {
        val calls = mutableListOf<Int?>()
        val sync = ReaderMarkerSync(this) { calls.add(it) }
        sync.schedule(1)
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
        sync.restore(2)
        sync.schedule(3)
        advanceTimeBy(2_000)
        sync.schedule(4)
        advanceUntilIdle()
        sync.schedule(4)
        advanceUntilIdle()
        assertEquals(listOf(4), calls)
    }
}
