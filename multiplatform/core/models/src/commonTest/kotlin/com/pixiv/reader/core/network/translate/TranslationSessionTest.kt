package com.pixiv.reader.core.network.translate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class TranslationSessionTest {
    private var source = Any()
    private var current = true
    private var language = "en"
    private val settings = MutableStateFlow(TranslationSettings())
    private val sent = mutableListOf<String>()
    private fun TestScope.session(reply: suspend (String) -> String = { "translated $it" }) =
        TranslationSession(
            this, settings, { source }, { language }, { "https://hidden.invalid/path?secret" },
            translate = { text, config, target ->
                assertEquals(settings.value, config)
                assertEquals(language, target)
                sent += text
                reply(text)
            },
            current = { current },
        )

    @Test fun promptMustBeCurrentAndDismissalCannotBeReplayed() = runTest {
        val session = session()
        session.show("before")
        assertNull(session.confirm(0))
        session.requestConsent()
        assertTrue(session.state.value.confirming)
        assertNull(session.state.value.endpointHost)
        session.dismiss(0)
        session.requestConsent()
        assertNull(session.confirm(0))
        settings.value = settings.value.copy(llmModel = "fixture")
        assertNull(session.confirm(1))
        session.requestConsent()
        language = "ja"
        assertNull(session.confirm(2))
        session.requestConsent()
        source = Any()
        assertNull(session.confirm(3))
        session.requestConsent()
        current = false
        assertNull(session.confirm(4))
        runCurrent()
        assertTrue(sent.isEmpty())
        assertFalse(session.state.value.enabled)
        assertFalse(session.state.value.confirming)
    }

    @Test fun duplicateApprovalAndHiddenCachedTextSendOnlyOnce() = runTest {
        val session = session()
        session.requestConsent()
        repeat(2) {
            session.confirm(0)?.let { session.show("first") }
        }
        runCurrent()
        assertEquals("translated first", session.state.value.translated)
        session.show("first")
        session.show("second")
        runCurrent()
        session.show("first")
        assertEquals("translated first", session.state.value.translated)
        assertEquals(listOf("first", "second"), sent)
        assertFalse(session.state.value.toString().contains("first"))
        session.stop()
        assertNull(session.state.value.translated)
        session.requestConsent()
        session.confirm(1)
        session.show("first")
        runCurrent()
        assertEquals(listOf("first", "second", "first"), sent)
    }

    @Test fun changingTextCancelsQueuedAndRunningRequestsEvenWhenTextReturns() = runTest {
        val pending = CompletableDeferred<Unit>()
        val session = session {
            if (sent.size == 1) {
                withContext(NonCancellable) { pending.await() }
                "stale"
            } else "ok"
        }
        session.requestConsent()
        session.confirm(0)
        session.show("queued")
        source = Any()
        runCurrent()
        assertTrue(sent.isEmpty())
        session.requestConsent()
        session.confirm(1)
        session.show("same")
        runCurrent()
        session.stop()
        source = Any()
        session.requestConsent()
        session.confirm(2)
        session.show("same")
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertEquals("ok", session.state.value.translated)
        assertEquals(listOf("same", "same"), sent)
    }

    @Test fun cancellationAndAccountChangesAreSilentAndNeverRetryAutomatically() = runTest {
        val session = session {
            if (sent.size == 1) throw CancellationException("cancelled")
            current = false
            error("late failure")
        }
        repeat(2) {
            session.requestConsent()
            session.confirm(session.state.value.revision)
            session.show("caption")
            runCurrent()
            assertFalse(session.state.value.loading)
            assertFalse(session.state.value.enabled)
            assertNull(session.state.value.failure)
            session.retry()
        }
        runCurrent()
        assertEquals(2, sent.size)
    }

    @Test fun failuresAreClassifiedWithoutCopyingServiceDetails() = runTest {
        val session = session {
            when (sent.size) {
                1 -> throw IllegalArgumentException("private endpoint")
                2 -> " "
                3 -> error("private text")
                else -> "ok"
            }
        }
        session.requestConsent()
        session.confirm(0)
        session.show("hello")
        for (reason in listOf(TranslationFailure.SETTINGS, TranslationFailure.EMPTY, TranslationFailure.SERVICE)) {
            runCurrent()
            assertEquals(reason, session.state.value.failure)
            assertNull(session.state.value.translated)
            assertFalse(session.state.value.toString().contains("private"))
            session.retry()
        }
        runCurrent()
        assertEquals("ok", session.state.value.translated)
        assertEquals(List(4) { "hello" }, sent)
    }
}
