package com.pixiv.reader.testing

import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import com.pixiv.reader.core.network.session.NetworkSettings
import org.junit.Assert.*

internal object ConnectionSamples {
    val http = NetworkSettings(
        imageHost = "one.example.org", proxyMode = "http", proxyHost = "localhost", proxyPort = "8080",
    )
    val socks = http.copy(imageHost = "two.example.org", proxyMode = "socks")

    fun account(id: Long) = AccountResponse("fixture-$id", refresh_token = "sample-$id", user = User(id))

    fun assertAccountChanges(session: SessionManager) {
        val restored = session.snapshot().generation
        session.saveSession(account(41))
        val initial = session.snapshot()
        assertTrue(session.applyTokenRefresh(initial, "renewed", "renewed-refresh", 3600))
        val renewed = session.snapshot()
        assertEquals(initial.generation, renewed.generation)
        assertFalse(session.logoutIfCurrent(initial))
        assertFalse(session.switchAccount(41))
        session.saveSession(account(82))
        assertTrue(session.switchAccount(41))
        assertEquals("renewed", session.accessToken())
        assertFalse(session.applyTokenRefresh(renewed, "late", "late", 10))
        val prior = session.snapshot()
        session.saveSession(account(41))
        assertFalse(session.logoutIfCurrent(prior))
        assertEquals(restored + 4, session.snapshot().generation)
        session.logout()
        assertEquals(restored + 5, session.snapshot().generation)
        assertEquals(listOf(82L), session.savedAccounts().map { it.id })
    }
}
