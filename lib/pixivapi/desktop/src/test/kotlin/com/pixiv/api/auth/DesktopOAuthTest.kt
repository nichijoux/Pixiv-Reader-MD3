package com.pixiv.api.auth

import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthConfig
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.network.PixivClient
import com.pixiv.api.network.PixivNetwork
import java.io.IOException
import java.net.Proxy
import okhttp3.Dns
import okio.Buffer
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue

class DesktopOAuthTest {
    @Test fun oauthUsesConfiguredProxyAndNeverReplaysSubmittedForms() = runBlocking {
        val session = SimpleSessionManager(object : SessionStore {
            override fun loadAccount(): AccountResponse? = null
            override fun saveAccount(account: AccountResponse) = Unit
            override fun getCookie() = ""
            override fun clear() = Unit
        })
        val proxy = PixivNetwork.proxy(Proxy.Type.HTTP, "localhost", 8080)
        val config = PixivNetwork(proxy = proxy)
        val submitted = ConcurrentLinkedQueue<String>()
        val clients = PixivClient.assemble(session, config, false, {}) { builder ->
            val settings = builder.build()
            assertSame(proxy, settings.proxy)
            assertSame(Dns.SYSTEM, settings.dns)
            assertFalse(settings.retryOnConnectionFailure)
            DesktopOAuth.createClient(builder.addInterceptor { chain ->
                val request = chain.request()
                val body = requireNotNull(request.body)
                val grant = Buffer().also { body.writeTo(it) }.readUtf8()
                    .substringAfter("grant_type=").substringBefore('&')
                submitted += "${request.url.host}/$grant/${body.isOneShot()}"
                throw IOException("Disconnected after upload")
            }, PixivOAuthConfig.PIXIV_ANDROID.copy(clientId = "test-id", clientSecret = "test-key"))
        }
        clients.use {
            val login = DesktopOAuth(it.oauthClient)
            assertTrue(runCatching { login.complete("test-code", "test-verifier") }.isFailure)
            assertTrue(runCatching { login.refresh("test-refresh") }.isFailure)
            assertEquals(listOf("oauth.secure.pixiv.net/authorization_code/true",
                "oauth.secure.pixiv.net/refresh_token/true"), submitted.toList())
        }
    }

    @Test fun refusesCodeAccompaniedByDenial() {
        assertNull(OAuthCallback.parse("pixiv://account/login?code=fixture&error=access_denied")?.code)
    }

    @Test fun rejectsInvalidOrAmbiguousCallbacks() {
        val url = "pixiv://account/login?code=a%2Fb&via=browser"
        assertEquals("a/b", OAuthCallback.parse(url)?.code)
        for (bad in listOf("https://account/login?code=x", "pixiv://account.evil/login?code=x",
            "pixiv://someone@account/login?code=x", "pixiv://account/login?code=%00",
            "pixiv://account/login?code=", "$url#fragment", "$url&%63ode=other")) {
            assertNull(OAuthCallback.parse(bad)?.code)
        }
    }

    @Test fun rejectedResponsesAndNetworkErrorsNeverExposeTheCallbackOrBody() = runBlocking {
        suspend fun rejected(status: Int, io: java.io.IOException? = null): DesktopOAuthFailure {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                if (io != null) throw io
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status)
                    .message("Test").body("""{"error":"private-body"}""".toResponseBody()).build()
            }.build()
            val oauth = DesktopOAuth(PixivOAuthClient(
                config = PixivOAuthConfig.PIXIV_ANDROID, baseClient = client, verifierStore = DesktopOAuth.verifierStore,
            ))
            val failure = runCatching { oauth.complete("private-code", "private-verifier") }.exceptionOrNull()
            assertTrue(failure is DesktopOAuthFailure)
            assertFalse(failure.toString().contains("private-"))
            assertNull(failure?.cause)
            return failure as DesktopOAuthFailure
        }
        for (status in listOf(400, 403, 429, 503)) {
            val refusal = rejected(status)
            assertEquals(status, refusal.httpStatus)
            assertEquals(DesktopOAuthFailure.Problem.REJECTED, refusal.problem)
        }
        assertEquals(DesktopOAuthFailure.Problem.RESPONSE, rejected(200).problem)
        assertEquals(DesktopOAuthFailure.Problem.TIMEOUT, rejected(0, java.net.SocketTimeoutException("private-body")).problem)
        assertEquals(DesktopOAuthFailure.Problem.DNS, rejected(0, java.net.UnknownHostException("private-body")).problem)
        assertEquals(DesktopOAuthFailure.Problem.TLS, rejected(0, javax.net.ssl.SSLException("private-body")).problem)
    }

    @Test fun realInterceptorChainReachesLoopbackOnLoginAndRefresh() = runBlocking {
        // 不能用提前返回的应用拦截器模拟此用例，否则会跳过登录库对 Android 平台类的访问。
        val endpoint = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val seen = ConcurrentLinkedQueue<Map<String, String>>()
        endpoint.createContext("/") { exchange ->
            exchange.use { call ->
                val form = call.requestBody.use { it.readBytes().decodeToString() }
                val headers = listOf("User-Agent", "App-OS", "App-OS-Version", "X-Client-Time", "X-Client-Hash",
                    "Authorization", "Cookie").associateWith { call.requestHeaders.getFirst(it).orEmpty() }
                val kind = form.split('&').first { it.startsWith("grant_type=") }.substringAfter('=')
                seen += headers + ("grant" to kind)
                val response = """{"user":{"id":"39","name":"sample","account":"test"},"token_type":"bearer",
                    "access_token":"first","refresh_token":"next","expires_in":3600,"scope":"test"}""".toByteArray()
                call.responseHeaders.add("Content-Type", "application/json")
                call.sendResponseHeaders(200, response.size.toLong())
                call.responseBody.use { it.write(response) }
            }
        }
        endpoint.start()
        try {
            val config = PixivOAuthConfig.PIXIV_ANDROID.copy(
                clientId = "test-id", clientSecret = "test-secret",
                oauthBaseUrl = "http://127.0.0.1:${endpoint.address.port}/",
            )
            val oauth = DesktopOAuth(DesktopOAuth.createClient(OkHttpClient.Builder(), config))
            val attempt = oauth.start(false)
            assertEquals(39L, oauth.complete("fixture", attempt.verifier).user?.id)
            assertEquals("next", oauth.refresh("previous").refresh_token)
            assertEquals(listOf("authorization_code", "refresh_token"), seen.map { it["grant"] })
            for (headers in seen) {
                assertTrue(headers.getValue("User-Agent").startsWith("PixivReader/"))
                assertTrue(headers["App-OS"] in setOf("Windows", "Linux", "Desktop"))
                for (name in listOf("App-OS-Version", "X-Client-Time", "X-Client-Hash")) {
                    assertTrue(name, headers.getValue(name).isNotBlank())
                }
                assertEquals("", headers["Authorization"])
                assertEquals("", headers["Cookie"])
            }
        } finally {
            endpoint.stop(0)
        }
    }

    @Test fun authorizationAndRefreshUseVendorOnJvm() = runBlocking {
        val forms = mutableListOf<Map<String, String>>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val body = chain.request().body as FormBody
            forms.add((0 until body.size).associate { body.name(it) to body.value(it) })
            val json = """{"user":{"id":"39","name":"sample","account":"test"},"token_type":"bearer",
                "access_token":"first","refresh_token":"next","expires_in":3600,"scope":"test"}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(json.toResponseBody()).build()
        }.build()
        val oauth = DesktopOAuth(PixivOAuthClient(
            config = PixivOAuthConfig.PIXIV_ANDROID, baseClient = client, verifierStore = DesktopOAuth.verifierStore,
        ))
        val attempt = oauth.start(false)
        assertNotEquals(attempt.verifier, oauth.start(true).verifier)
        val challenge = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(attempt.verifier.toByteArray()))
        assertTrue(attempt.url.contains(challenge))
        assertFalse(attempt.url.contains(attempt.verifier))
        val user = oauth.complete("fixture", attempt.verifier)
        assertEquals(39L, user.user?.id)
        assertEquals("next", oauth.refresh(" previous ").refresh_token)
        assertEquals("fixture", forms[0]["code"])
        assertEquals(attempt.verifier, forms[0]["code_verifier"])
        assertEquals("previous", forms[1]["refresh_token"])
    }
}
