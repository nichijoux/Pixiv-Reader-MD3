package com.pixiv.api.auth

import ceui.pixiv.login.PixivOAuthResponse
import ceui.pixiv.login.PixivOAuthResult
import com.google.gson.Gson
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthRefresherTest {
    @Test
    fun `旧刷新成功不能覆写后来登录的账号或返回旧 bearer`() = runBlocking {
        val store = MemoryStore()
        val session = SimpleSessionManager(store)
        session.saveSession(account(1))
        val response = CompletableDeferred<PixivOAuthResult>()
        val refresher = AuthRefresher(session) { response.await() }
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            refresher.refreshAndGetBearer("Bearer access-1")
        }
        val next = account(2)
        session.logout()
        session.saveSession(next)
        response.complete(success())

        assertNull(pending.await())
        assertSame(next, session.currentUser)
        assertSame(next, store.account)
    }

    @Test
    fun `旧刷新失效不能登出后来登录的账号或发送失效事件`() = runBlocking {
        val store = MemoryStore()
        val session = SimpleSessionManager(store)
        session.saveSession(account(1))
        var invalidations = 0
        val response = CompletableDeferred<PixivOAuthResult>()
        val refresher = AuthRefresher(session, { invalidations++ }) { response.await() }
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            refresher.refreshAndGetBearer("Bearer access-1")
        }
        val next = account(2)
        session.saveSession(next)
        response.complete(invalidToken())

        assertNull(pending.await())
        assertSame(next, session.currentUser)
        assertSame(next, store.account)
        assertEquals(0, invalidations)
    }

    @Test
    fun `登出后迟到的成功结果不能复活会话`() = runBlocking {
        val store = MemoryStore()
        val session = SimpleSessionManager(store)
        session.saveSession(account(1))
        val response = CompletableDeferred<PixivOAuthResult>()
        val refresher = AuthRefresher(session) { response.await() }
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            refresher.refreshAndGetBearer("Bearer access-1")
        }
        session.logout()
        response.complete(success())

        assertNull(pending.await())
        assertFalse(session.isLoggedIn)
        assertNull(store.account)
    }

    @Test
    fun `重新登录同一账号对象也使旧快照失效`() {
        val session = SimpleSessionManager(MemoryStore())
        val account = account(1)
        session.saveSession(account)
        val previous = session.snapshot()
        session.logout()
        session.saveSession(account)

        assertFalse(session.applyTokenRefresh(previous, "late", "late-refresh", 3600))
        assertFalse(session.logoutIfCurrent(previous))
        assertSame(account, session.currentUser)
    }

    @Test
    fun `当前账号 refresh token 失效仍正常清理和通知`() = runBlocking {
        val store = MemoryStore()
        val session = SimpleSessionManager(store)
        session.saveSession(account(1))
        var invalidations = 0
        val refresher = AuthRefresher(session, { invalidations++ }) { invalidToken() }

        assertNull(refresher.refreshAndGetBearer("Bearer access-1"))
        assertFalse(session.isLoggedIn)
        assertNull(store.account)
        assertEquals(1, invalidations)
    }

    @Test
    fun `同一会话并发过期请求只刷新一次并保留用户元数据`() = runBlocking {
        val session = SimpleSessionManager(MemoryStore())
        val original = account(1)
        session.saveSession(original)
        val snapshot = session.snapshot()
        val response = CompletableDeferred<PixivOAuthResult>()
        var requests = 0
        val refresher = AuthRefresher(session) {
            requests++
            assertEquals("refresh-1", it)
            response.await()
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            refresher.refreshAndGetBearer(snapshot.bearer, snapshot)
        }
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            refresher.refreshAndGetBearer(snapshot.bearer, snapshot)
        }
        response.complete(success())

        assertEquals("Bearer renewed", first.await())
        assertEquals("Bearer renewed", second.await())
        assertEquals(1, requests)
        assertSame(original.user, session.currentUser?.user)
        assertEquals("renewed-refresh", session.refreshToken())
        assertEquals(snapshot.generation, session.snapshot().generation)
        assertFalse(session.logoutIfCurrent(snapshot))
    }

    @Test
    fun `旧请求等待刷新锁期间切换账号不得复用新账号 bearer`() = runBlocking {
        val session = SimpleSessionManager(MemoryStore())
        session.saveSession(account(1))
        val snapshot = session.snapshot()
        val response = CompletableDeferred<PixivOAuthResult>()
        var requests = 0
        val refresher = AuthRefresher(session) { requests++; response.await() }
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            refresher.refreshAndGetBearer(snapshot.bearer, snapshot)
        }
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            refresher.refreshAndGetBearer(snapshot.bearer, snapshot)
        }
        session.saveSession(account(2))
        response.complete(success())

        assertNull(first.await())
        assertNull(waiting.await())
        assertEquals(1, requests)
        assertTrue(session.isLoggedIn)
        assertEquals(2L, session.loggedInUid)
    }

    private fun account(id: Long) = AccountResponse(
        access_token = "access-$id", refresh_token = "refresh-$id", user = User(id = id, name = "user-$id"),
    )

    private fun success(): PixivOAuthResult.Success {
        val response = Gson().fromJson(
            """{"accessToken":"renewed","refreshToken":"renewed-refresh","expiresIn":3600,"tokenType":"bearer","scope":"","issuedAtMillis":0}""",
            PixivOAuthResponse::class.java,
        )
        return PixivOAuthResult.Success(response, "{}")
    }

    private fun invalidToken() = PixivOAuthResult.Failure.ServerRejected(400, "Invalid refresh token", null)

    private class MemoryStore : SessionStore {
        var account: AccountResponse? = null
        override fun loadAccount() = account
        override fun saveAccount(account: AccountResponse) { this.account = account }
        override fun getCookie() = ""
        override fun clear() { account = null }
    }
}
