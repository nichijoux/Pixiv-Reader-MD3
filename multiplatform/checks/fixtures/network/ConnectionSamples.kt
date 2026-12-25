package com.pixiv.reader.testing

import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.core.network.session.SessionVersion
import com.pixiv.reader.core.network.session.WebSite
import org.junit.Assert.*

internal object ConnectionSamples {
    val http = NetworkSettings(
        imageHost = "one.example.org", proxyMode = "http", proxyHost = "localhost", proxyPort = "8080",
    )
    val socks = http.copy(imageHost = "two.example.org", proxyMode = "socks")

    fun account(id: Long) = AccountResponse("fixture-$id", refresh_token = "sample-$id", user = User(id))

    suspend fun assertSiteChanges(version: (WebSite) -> Long, change: suspend (WebSite, String) -> Unit) {
        val web = version(WebSite.PIXIV)
        val fanbox = version(WebSite.FANBOX)
        change(WebSite.PIXIV, "csrf_token=one")
        assertEquals(web + 1, version(WebSite.PIXIV))
        assertEquals(fanbox, version(WebSite.FANBOX))
        change(WebSite.FANBOX, "sample")
        change(WebSite.FANBOX, "sample")
        assertEquals(fanbox + 1, version(WebSite.FANBOX))
        assertEquals(web + 1, version(WebSite.PIXIV))
        change(WebSite.PIXIV, "")
        assertEquals(web + 2, version(WebSite.PIXIV))
        assertEquals(fanbox + 1, version(WebSite.FANBOX))
    }

    suspend fun assertConnections(
        version: () -> SessionVersion,
        apply: (NetworkSettings) -> Unit,
        activate: suspend (Long) -> Unit,
        logout: suspend () -> Unit,
    ) {
        val start = version()
        assertEquals(0L, start.connection)
        apply(http)
        assertEquals(SessionVersion(start.generation, 1), version())
        apply(http.copy(imageHost = " ONE.EXAMPLE.ORG ", proxyHost = " LOCALHOST ", proxyPort = "08080"))
        assertEquals(SessionVersion(start.generation, 1), version())
        apply(socks)
        assertEquals(SessionVersion(start.generation, 2), version())
        assertThrows(IllegalArgumentException::class.java) { apply(socks.copy(proxyPort = "65536")) }
        assertEquals(SessionVersion(start.generation, 2), version())
        activate(41)
        assertEquals(SessionVersion(start.generation + 1, 3), version())
        activate(41)
        assertEquals(SessionVersion(start.generation + 1, 3), version())
        activate(82)
        assertEquals(SessionVersion(start.generation + 2, 4), version())
        logout()
        assertEquals(SessionVersion(start.generation + 3, 5), version())
    }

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
