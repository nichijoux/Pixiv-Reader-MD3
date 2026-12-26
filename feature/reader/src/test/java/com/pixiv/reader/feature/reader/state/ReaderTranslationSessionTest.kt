package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.network.translate.TranslationProvider
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.effectiveTargetLang
import com.pixiv.reader.core.network.translate.translationHost
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.readerTranslationSegments
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderTranslationSessionTest {
    private val text = NovelDocument(
        listOf(
            NovelBlock.Heading("alpha", startChar = 0, endChar = 5),
            NovelBlock.Image("https://example.invalid/unused.jpg"),
            NovelBlock.Paragraph("beta", 6, 10),
            NovelBlock.Quote("gamma", 11, 16),
        ),
        "alpha\nbeta\ngamma",
    )
    private val settings = MutableStateFlow(TranslationSettings(targetLanguage = "zh-CN"))
    private var source: NovelDocument? = text
    private val sent = mutableListOf<String>()

    private fun session(
        scope: CoroutineScope,
        indexingDelay: Long = 0L,
        response: suspend (String) -> String = { "translation: $it" },
    ) = ReaderTranslationController(
        scope,
        settings,
        currentDocument = { source },
        language = { it.effectiveTargetLang() },
        endpointHost = { it.translationHost() },
        buildIndex = {
            delay(indexingDelay)
            readerTranslationSegments(it)
        },
    ) { part, approved, target ->
        assertEquals(settings.value, approved)
        assertEquals(approved.effectiveTargetLang(), target)
        sent.add(part)
        response(part)
    }

    @Test fun replacingDocumentBeforeApprovalAndReplayingDismissedRevisionSendNothing() = runTest {
        val session = session(this)
        session.start(0, 0)
        assertFalse(session.state.value.enabled)
        session.requestConsent()
        assertTrue(session.state.value.confirming)
        source = text.copy()
        session.start(0, 0)
        assertFalse(session.state.value.confirming)
        session.requestConsent()
        val revision = session.state.value.revision
        session.dismiss(revision)
        session.requestConsent()
        session.start(revision, 0)
        advanceUntilIdle()
        assertTrue(sent.isEmpty())
        assertFalse(session.state.value.enabled)
        assertTrue(session.state.value.confirming)
    }

    @Test fun onlyConfirmedParagraphIsSentAndManualNavigationDoesNotChangeSourceProgress() = runTest {
        val original = ReaderProgress().apply { update(text, 7, atEnd = false) }
        val session = session(this)
        session.follow(7)
        session.retry()
        session.move(1)
        advanceUntilIdle()
        assertTrue(sent.isEmpty())

        session.requestConsent()
        session.start(session.state.value.revision, original.offset)
        advanceUntilIdle()
        assertEquals(listOf("beta"), sent)
        assertEquals(1, session.state.value.index)
        assertEquals(3, session.state.value.count)
        session.move(1)
        advanceUntilIdle()
        session.follow(9)
        assertEquals("translation: gamma", session.state.value.translated)
        session.move(-1)
        advanceUntilIdle()
        assertEquals(listOf("beta", "gamma"), sent)
        assertEquals("translation: beta", session.state.value.translated)
        assertEquals(7, original.restoreOffset)
        assertEquals(43, original.percentage.value)
        assertEquals("alpha\nbeta\ngamma", text.fullText)
    }

    @Test fun followIsDebouncedByOriginalSegmentWithNoAdjacentPrefetch() = runTest {
        val session = session(this)
        session.requestConsent()
        session.start(0, 1)
        runCurrent()
        session.follow(5)
        assertEquals("beta", session.state.value.original)
        assertNull(session.state.value.translated)
        advanceTimeBy(400)
        session.follow(11)
        advanceTimeBy(449)
        runCurrent()
        assertEquals(listOf("alpha"), sent)
        session.follow(text.textLength)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("alpha", "gamma"), sent)
        assertEquals(2, session.state.value.index)
        session.follow(8)
        session.stop()
        advanceUntilIdle()
        assertEquals(listOf("alpha", "gamma"), sent)
        assertFalse(session.state.value.enabled)
        assertEquals("", session.state.value.original)
        assertNull(session.state.value.translated)
    }

    @Test fun changingSettingsWithSameProviderInvalidatesDialogAndPendingWork() = runTest {
        settings.value = TranslationSettings(
            provider = TranslationProvider.CUSTOM_LLM.id,
            llmBaseUrl = "https://alice:demo@example.invalid/api?redacted=test",
            targetLanguage = "en",
        )
        val session = session(this)
        assertEquals("example.invalid", session.state.value.endpointHost)
        assertEquals("en", session.state.value.targetLang)
        session.requestConsent()
        val stale = session.state.value.revision
        settings.value = settings.value.copy(llmBaseUrl = "https://example.invalid/other")
        session.start(stale, 1)
        advanceUntilIdle()
        assertTrue(sent.isEmpty())
        assertFalse(session.state.value.enabled)

        val approved = session.state.value.revision
        session.requestConsent()
        session.start(approved, 1)
        runCurrent()
        session.follow(8)
        settings.value = settings.value.copy(llmModel = "other-model")
        advanceUntilIdle()
        assertFalse(session.state.value.enabled)
        session.requestConsent()
        session.start(approved, 1)
        advanceUntilIdle()
        assertEquals(listOf("alpha"), sent)
        session.requestConsent()
        session.start(session.state.value.revision, 1)
        advanceUntilIdle()
        assertEquals(listOf("alpha", "alpha"), sent)
    }

    @Test fun lateResponseCannotOverwriteNewerParagraphOrAClosedSession() = runTest {
        val late = CompletableDeferred<Unit>()
        val session = session(this) {
            if (it == "alpha") withContext(NonCancellable) { late.await() }
            "result $it"
        }
        session.requestConsent()
        session.start(0, 2)
        runCurrent()
        session.move(1)
        runCurrent()
        assertEquals("result beta", session.state.value.translated)
        late.complete(Unit)
        advanceUntilIdle()
        assertEquals("result beta", session.state.value.translated)
        session.stop()
        session.requestConsent()
        session.start(0, 2)
        advanceUntilIdle()
        assertFalse(session.state.value.enabled)
        assertNull(session.state.value.translated)
    }

    @Test fun changedDocumentOrInvalidatedSessionStopsInFlightWork() = runTest {
        val session = session(this) {
            delay(500)
            "late"
        }
        session.requestConsent()
        session.start(0, 5)
        runCurrent()
        source = text.copy()
        advanceUntilIdle()
        assertFalse(session.state.value.enabled)
        assertNull(session.state.value.translated)
        session.requestConsent()
        session.start(session.state.value.revision, 2)
        runCurrent()
        source = null
        session.refreshConsent()
        advanceUntilIdle()
        assertFalse(session.state.value.enabled)
        assertNull(session.state.value.translated)
        assertEquals(listOf("beta", "alpha"), sent)
    }

    @Test fun failureKeepsSourceAndRetryOnlySendsTheSameSegment() = runTest {
        val session = session(this) {
            if (sent.size == 1) error("Do not expose error details")
            "success"
        }
        session.requestConsent()
        session.start(0, 6)
        advanceUntilIdle()
        assertEquals("beta", session.state.value.original)
        assertTrue(session.state.value.failed)
        assertFalse(session.state.value.loading)
        assertNull(session.state.value.translated)
        session.retry()
        advanceUntilIdle()
        assertEquals("success", session.state.value.translated)
        assertFalse(session.state.value.failed)
        assertEquals(listOf("beta", "beta"), sent)
    }

    @Test fun indexingHonoursLatestAnchorAndStopBeforeDispatch() = runTest {
        val session = session(this, indexingDelay = 100)
        session.requestConsent()
        session.start(0, 0)
        runCurrent()
        session.follow(text.textLength)
        advanceUntilIdle()
        assertEquals(listOf("gamma"), sent)
        session.stop()
        session.requestConsent()
        session.start(session.state.value.revision, 0)
        runCurrent()
        session.stop()
        advanceUntilIdle()
        assertEquals(listOf("gamma"), sent)
    }

    @Test fun imageOnlyDocumentHasNoNetworkOrStuckSpinner() = runTest {
        source = NovelDocument(listOf(NovelBlock.Image("unused")), "")
        val session = session(this)
        session.requestConsent()
        session.start(0, 0)
        advanceUntilIdle()
        assertTrue(sent.isEmpty())
        assertEquals(0, session.state.value.count)
        assertFalse(session.state.value.loading)
        assertFalse(session.state.value.failed)
    }
}
