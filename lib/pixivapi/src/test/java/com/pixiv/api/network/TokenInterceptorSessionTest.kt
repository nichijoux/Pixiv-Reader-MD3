package com.pixiv.api.network

import com.pixiv.api.auth.AuthRefresher
import com.pixiv.api.auth.SessionStore
import com.pixiv.api.auth.SessionSnapshot
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import java.io.IOException
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class TokenInterceptorSessionTest {
    @Test(expected = IOException::class)
    fun queuedWebCallsNeverBorrowTheNextCookie() {
        val client = OkHttpClient.Builder()
            .addInterceptor(WebHeaderInterceptor { "sample-b" })
            .addInterceptor { error("old request reached transport") }
            .build()
        val queued = Request.Builder().url("https://www.pixiv.net/test")
            .tag(WebOwner::class.java, WebOwner("sample-a")).build()
        client.newCall(queued).execute().close()
    }

    @Test(expected = IOException::class)
    fun webBodyFromThePreviousCookieIsRejected() {
        var cookie = "sample-a"
        val client = OkHttpClient.Builder()
            .addInterceptor(WebHeaderInterceptor { cookie })
            .addInterceptor { chain ->
                assertEquals("sample-a", chain.request().header("Cookie"))
                cookie = "sample-b"
                response(chain.request(), "old profile").newBuilder().code(200).build()
            }
            .build()
        client.newCall(Request.Builder().url("https://www.pixiv.net/test").build()).execute().close()
    }

    @Test fun formBytesHeadersAndLengthSurviveOneShotGuard() {
        val form = FormBody.Builder().add("key", "样例 & +").build()
        val post = Request.Builder().url("https://example.com/test").post(form).build().onceForWrite()
        val once = requireNotNull(post.body)
        assertEquals(true, once.isOneShot())
        assertSame(post, post.onceForWrite())
        assertEquals(form.contentType(), once.contentType())
        assertEquals(form.contentLength(), once.contentLength())
        val expected = okio.Buffer().apply { form.writeTo(this) }
        assertEquals(expected, okio.Buffer().apply { once.writeTo(this) })
    }

    @Test fun writesAreNotReplayedWhenAConcurrentRefreshSucceeds() {
        val session = session()
        val attempts = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(HeaderInterceptor(session))
            .addInterceptor(TokenInterceptor(session, AuthRefresher(session) { error("already refreshed") }))
            .addInterceptor { chain ->
                val request = chain.request()
                attempts += request.method
                if (attempts.size == 1) {
                    session.applyTokenRefresh(session.snapshot(), "renewed", "rotated", 3600)
                }
                response(request, "Error occurred at the OAuth process")
            }
            .build()
        val request = Request.Builder().url("https://example.com/test")
            .post(FormBody.Builder().add("id", "1").build()).build()
        client.newCall(request).execute().use { assertEquals(400, it.code) }
        assertEquals(listOf("POST"), attempts)
        assertEquals("renewed", session.accessToken())
    }

    @Test fun getMayUseANewBearerFromTheSameLoginOnce() {
        val session = session()
        val attempts = mutableListOf<String?>()
        val client = OkHttpClient.Builder()
            .addInterceptor(HeaderInterceptor(session))
            .addInterceptor(TokenInterceptor(session, AuthRefresher(session) { error("already refreshed") }))
            .addInterceptor { chain ->
                val request = chain.request()
                attempts += request.header("authorization")
                if (attempts.size == 1) {
                    session.applyTokenRefresh(session.snapshot(), "renewed", "rotated", 3600)
                }
                response(request, "Error occurred at the OAuth process")
            }
            .build()
        client.newCall(Request.Builder().url("https://example.com/test").build())
            .execute().use { assertEquals(400, it.code) }
        assertEquals(listOf("Bearer a", "Bearer renewed"), attempts)
    }

    @Test(expected = IOException::class)
    fun lateSuccessfulBodyCannotReachTheNextLogin() {
        val session = session()
        val client = OkHttpClient.Builder()
            .addInterceptor(HeaderInterceptor(session))
            .addInterceptor { chain ->
                session.saveSession(requireNotNull(session.currentUser))
                response(chain.request(), "old profile").newBuilder().code(200).build()
            }
            .build()
        client.newCall(Request.Builder().url("https://example.com/test").build()).execute().close()
    }

    @Test(expected = IOException::class)
    fun queuedRequestCannotUseNewCredentials() {
        val session = session()
        val request = Request.Builder().url("https://example.com/test")
            .tag(SessionSnapshot::class.java, session.snapshot()).build()
        session.saveSession(AccountResponse(access_token = "b", user = User(id = 2)))
        OkHttpClient.Builder().addInterceptor(HeaderInterceptor(session))
            .addInterceptor { error("must not send queued request") }
            .build().newCall(request.withEnqueueSession(session)).execute().close()
    }

    @Test
    fun `旧请求失效响应不能登出新账号`() {
        val session = session()
        val next = AccountResponse(access_token = "b", refresh_token = "rb", user = User(id = 2))
        var invalidations = 0
        val refresher = AuthRefresher(session) { error("must not refresh") }
        val client = OkHttpClient.Builder()
            .addInterceptor(HeaderInterceptor(session))
            .addInterceptor(TokenInterceptor(session, refresher) { invalidations++ })
            .addInterceptor { chain ->
                session.saveSession(next)
                response(chain.request(), "Invalid refresh token")
            }
            .build()

        client.newCall(Request.Builder().url("https://example.com/test").build()).execute().use {
            assertEquals(400, it.code)
        }
        assertSame(next, session.currentUser)
        assertEquals(0, invalidations)
    }

    @Test
    fun `请求携带的旧会话快照阻止使用新账号重放`() {
        val session = session()
        val next = AccountResponse(access_token = "b", refresh_token = "rb", user = User(id = 2))
        var attempts = 0
        var refreshes = 0
        val refresher = AuthRefresher(session) { refreshes++; error("must not refresh") }
        val client = OkHttpClient.Builder()
            .addInterceptor(HeaderInterceptor(session))
            .addInterceptor { chain ->
                session.saveSession(next)
                chain.proceed(chain.request())
            }
            .addInterceptor(TokenInterceptor(session, refresher))
            .addInterceptor { chain ->
                attempts++
                assertEquals("Bearer a", chain.request().header("authorization"))
                response(chain.request(), "Error occurred at the OAuth process")
            }
            .build()

        try {
            client.newCall(Request.Builder().url("https://example.com/test").build()).execute().close()
            fail("stale request must not replay")
        } catch (_: IOException) {
            assertSame(next, session.currentUser)
            assertEquals(1, attempts)
            assertEquals(0, refreshes)
        }
    }

    private fun response(request: Request, message: String) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(400).message("Bad Request")
        .body(message.toResponseBody()).build()

    private fun session() = SimpleSessionManager(object : SessionStore {
        override fun loadAccount(): AccountResponse? = null
        override fun saveAccount(account: AccountResponse) = Unit
        override fun getCookie() = ""
        override fun clear() = Unit
    }).apply {
        saveSession(AccountResponse(access_token = "a", refresh_token = "ra", user = User(id = 1)))
    }
}
