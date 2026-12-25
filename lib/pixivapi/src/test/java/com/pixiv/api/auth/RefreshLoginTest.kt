package com.pixiv.api.auth

import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthConfig
import ceui.pixiv.login.VerifierStore
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class RefreshLoginTest {
    private fun oauth(body: String, exchange: Boolean = false): PixivOAuth {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val form = request.body as FormBody
            val fields = (0 until form.size).associate { form.name(it) to form.value(it) }
            if (exchange) {
                assertEquals("authorization_code", fields["grant_type"])
                assertEquals("sample+code", fields["code"])
                assertEquals("one-attempt", fields["code_verifier"])
            } else {
                assertEquals("refresh_token", fields["grant_type"])
                assertEquals("test-token", fields["refresh_token"])
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val verifier = object : VerifierStore {
            override fun save(verifier: String) = error("unexpected PKCE")
            override fun clear() = error("unexpected PKCE")
            override fun load(): String? = error("unexpected PKCE")
        }
        return PixivOAuth(PixivOAuthClient(
            config = PixivOAuthConfig.PIXIV_ANDROID,
            baseClient = client,
            verifierStore = verifier,
        ))
    }

    @Test fun exchangedAttemptNeverReloadsTheVerifier() = runBlocking {
        val auth = oauth("""{"access_token":"access","refresh_token":"rotated","expires_in":3600,
            "token_type":"bearer","scope":"test","user":{"id":"12","name":"name","account":"user"}}""",
            exchange = true)
        val result = auth.exchangeCode("sample+code", "one-attempt") as PixivAuthResult.Success
        assertEquals(12L, result.account.user?.id)
    }

    @Test
    fun tokenLoginUsesRotatedCredentialsAndProfile() = runBlocking {
        val auth = oauth("""{"access_token":"access","refresh_token":"rotated","expires_in":3600,
            "token_type":"bearer","scope":"test","user":{"id":"12","name":"name","account":"user"}}""")
        val result = auth.loginWithRefreshToken(" test-token ") as PixivAuthResult.Success
        assertEquals(12L, result.account.user?.id)
        assertEquals("rotated", result.account.refresh_token)
    }

    @Test
    fun tokenResponseWithoutIdentityIsRejected() = runBlocking {
        val auth = oauth("""{"access_token":"access","refresh_token":"rotated","expires_in":3600}""")
        assertTrue(auth.loginWithRefreshToken("test-token") is PixivAuthResult.Failure)
    }
}
