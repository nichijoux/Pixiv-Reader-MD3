package com.pixiv.reader.app.widget

import com.pixiv.api.auth.SessionStore
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetAccountTest {
    private val session = SimpleSessionManager(object : SessionStore {
        override fun loadAccount(): AccountResponse? = null
        override fun saveAccount(account: AccountResponse) = Unit
        override fun getCookie(): String = ""
        override fun clear() = Unit
    })

    @Test
    fun cachedContentRequiresAnExplicitMatchingOwner() {
        assertFalse(WidgetAccount.from(session).ownsCache(WidgetAccount.UNKNOWN_OWNER))
        assertTrue(WidgetAccount.from(session).ownsCache(0L))

        session.signIn(10L)
        val first = WidgetAccount.from(session)
        assertTrue(first.ownsCache(10L))
        assertFalse(first.ownsCache(0L))

        session.signIn(20L)
        assertFalse(WidgetAccount.from(session).ownsCache(first.uid))

        session.logout()
        assertFalse(WidgetAccount.from(session).ownsCache(first.uid))
    }

    @Test
    fun backgroundRefreshCannotPublishAfterSwitchingAwayAndBack() {
        session.signIn(10L)
        val start = WidgetAccount.from(session)
        session.signIn(20L)
        session.signIn(10L)
        val current = WidgetAccount.from(session)
        assertTrue(current.ownsCache(start.uid))
        assertNotEquals(start, current)
    }

    @Test
    fun ordinaryTokenRenewalDoesNotInvalidateTheSameRefresh() {
        session.signIn(10L)
        val start = WidgetAccount.from(session)
        assertTrue(session.applyTokenRefresh(session.snapshot(), "refreshed", "renewed", 3_600))
        assertEquals(start, WidgetAccount.from(session))
    }

    private fun SimpleSessionManager.signIn(uid: Long) =
        saveSession(AccountResponse("test", refresh_token = "test-refresh", user = User(uid)))
}
