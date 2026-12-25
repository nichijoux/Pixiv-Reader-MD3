package com.pixiv.reader.core.network.session

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LoginAttemptsTest {
    private var time = 1_000_000L
    private var saved: PendingLogin? = null
    private fun restore() = LoginAttempts(this, { saved }, { saved = it }) { time }
    private val uri = "pixiv://account/login?code=sample%2Bcode"

    @Test fun callbackIsTakenBeforeExchangeEvenAcrossTwoCollectors() = runBlocking {
        restore().begin("sample")
        val results = List(16) { async(Dispatchers.Default) { restore().reply(uri) } }.awaitAll()
        val exchange = results.filterIsInstance<LoginReply.Exchange>().single()
        assertEquals("sample+code", exchange.code)
        assertEquals("sample", exchange.verifier)
        assertEquals(15, results.count { it == LoginReply.Missing })
        assertNull(saved)
    }

    @Test fun ambiguousResponsesDoNotConsumeButDenialAndCancellationDo() {
        val login = restore()
        login.begin("sample")
        for (invalid in listOf("$uri&code=other", "$uri&error=denied", "$uri#fragment", "$uri%FF",
            "pixiv://account/login?error=", "pixiv://account/login?code=%00", "pixiv://account/other?code=test")) {
            assertEquals(LoginReply.Invalid, login.reply(invalid))
        }
        assertEquals(LoginReply.Denied, login.reply("pixiv://account/login?error=access_denied"))
        assertEquals(LoginReply.Missing, login.reply(uri))
        login.begin("next")
        login.cancel()
        assertEquals(LoginReply.Missing, restore().reply(uri))
    }

    @Test fun deadlineIncludesLastMillisecondAndRejectsClockRollback() {
        val issued = time
        for (elapsed in listOf(600_000L, 600_001L, -1L, Long.MAX_VALUE - issued)) {
            time = issued
            restore().begin("fixture", webOnly = true)
            time += elapsed
            assertEquals(if (elapsed == 600_000L) LoginReply.Web else LoginReply.Missing, restore().reply(uri))
            assertNull(saved)
        }
    }
}
