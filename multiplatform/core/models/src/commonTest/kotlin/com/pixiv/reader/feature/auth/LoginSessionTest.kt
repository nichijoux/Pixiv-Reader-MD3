package com.pixiv.reader.feature.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LoginSessionTest {
    @Test fun repeatedTapIsIgnoredButCallbackWaitsAndStaleSessionCannotRestart() = runTest {
        var active = true
        val session = LoginSession(this, { active }) { "unexpected error" }
        val release = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        session.submit {
            calls += "start"
            release.await()
            null
        }
        session.submit {
            calls += "duplicate"
            null
        }
        val callback = launch(start = CoroutineStart.UNDISPATCHED) {
            session.callback {
                calls += "callback"
                "denied"
            }
        }
        assertTrue(session.state.value.busy)
        assertEquals(listOf("start"), calls)
        release.complete(Unit)
        callback.join()
        assertEquals("denied", session.state.value.error)
        session.dismissError()
        active = false
        session.submit {
            calls += "obsolete"
            null
        }
        assertFalse(session.state.value.busy)
        assertEquals(listOf("start", "callback"), calls)
    }
}
