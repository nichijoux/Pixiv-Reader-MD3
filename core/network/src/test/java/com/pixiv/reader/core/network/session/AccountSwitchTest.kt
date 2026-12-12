package com.pixiv.reader.core.network.session

import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import org.junit.Assert.*
import org.junit.Test

class AccountSwitchTest {
    private val disk = mutableMapOf(
        "session_account" to """{"access_token":"a","refresh_token":"ra","user":{"id":"1"}}""",
        "web_cookie" to "old",
    )
    private fun restore() = SimpleSessionManager(
        MmkvSessionStore(disk::get, { key, value -> disk[key] = value; true }, { disk.remove(it) }),
    ).apply { restore() }

    @Test
    fun migrationRefreshAndSwitchPreserveLatestTokens() {
        val session = restore()
        assertEquals(1L, session.loggedInUid)
        val first = session.snapshot()
        assertTrue(session.applyTokenRefresh(first, "a2", "ra2", 3600))
        assertEquals("old", session.cookie())
        assertFalse(disk.containsKey("session_account"))
        session.saveSession(AccountResponse("b", refresh_token = "rb", user = User(2)))
        assertEquals("", session.cookie())
        assertEquals(2L, restore().loggedInUid)
        assertFalse(session.switchAccount(99L))
        assertTrue(session.switchAccount(1L))
        assertFalse(session.applyTokenRefresh(first, "stale", "stale", 10))
        assertFalse(session.logoutIfCurrent(first))
        assertEquals("ra2", restore().refreshToken())
        assertEquals(2, restore().savedAccounts().size)
    }

    @Test
    fun logoutOrRevocationOnlyRemovesActiveAccount() {
        val session = restore()
        session.saveSession(AccountResponse("b", refresh_token = "rb", user = User(2)))
        session.saveSession(AccountResponse("b2", refresh_token = "rb2", user = User(2)))
        assertEquals(2, session.savedAccounts().size)
        assertTrue(session.logoutIfCurrent(session.snapshot()))
        val next = restore()
        assertFalse(next.isLoggedIn)
        assertEquals(listOf(1L), next.savedAccounts().map { it.id })
        assertTrue(next.switchAccount(1))
        assertEquals("a", next.accessToken())
        next.logout()
        assertTrue(restore().savedAccounts().isEmpty())
    }
}
