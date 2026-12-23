package com.pixiv.reader.desktop.network

import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthConfig
import com.pixiv.api.auth.DesktopOAuth
import com.pixiv.api.model.AccountResponse
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.security.MessageDigest
import java.util.Base64
import com.pixiv.api.model.User
import com.pixiv.api.network.ImageInterceptor
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.SignInFailure
import com.pixiv.reader.shared.SignInProblem
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files

class DesktopNetworkTest {
    @get:Rule val folder = TemporaryFolder()

    private class MemoryVault : SecretStorage {
        var data: ByteArray? = null
        var available = true
        override fun read() = data
        override fun write(value: ByteArray) {
            check(available)
            data = value
        }
    }

    private fun account(id: Long) = AccountResponse(
        user = User(id, name = "test-$id"), access_token = "sample", refresh_token = "rotating",
    )

    @Test fun desktopLinksKeepReaderDownloadsAndLoginSeparate() {
        assertEquals(com.pixiv.reader.shared.Destination.Reader(42), resolvePixivLink("pixiv://reader/42"))
        assertEquals(com.pixiv.reader.shared.Destination.Downloads, resolvePixivLink("pixiv://downloads"))
        assertNull(resolvePixivLink("pixiv://reader/0"))
        assertNull(resolvePixivLink("pixiv://reader/-1"))
        assertNull(resolvePixivLink("pixiv://reader/42?source=/private"))
        assertNull(resolvePixivLink("pixiv://account/login?code=sample"))
        assertTrue(runCatching { trustedCursor("https://app-api.pixiv.net.invalid/page") }.isFailure)
        assertTrue(runCatching { trustedCursor("https://a@app-api.pixiv.net/page") }.isFailure)
        assertTrue(runCatching { trustedCursor("http://app-api.pixiv.net/page") }.isFailure)
        val page = "https://app-api.pixiv.net/v1/illust/recommended?offset=20"
        assertEquals(page, trustedCursor(page))
    }

    @Test fun desktopRedirectSurvivesRestartAndEstablishesExactlyOneSession() = runBlocking {
        val vault = MemoryVault()
        val invalid = folder.root.toPath().resolve("invalid")
        var challenge: String? = null
        var exchanges = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            exchanges++
            val body = chain.request().body as FormBody
            val data = (0 until body.size).associate { body.name(it) to body.value(it) }
            val verifier = requireNotNull(data["code_verifier"])
            val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
            assertEquals(challenge, Base64.getUrlEncoder().withoutPadding().encodeToString(digest))
            assertEquals("test/code+", data["code"])
            val bodyText = """{"user":{"id":"42","account":"local","name":"Fixture","is_premium":true},
                 "access_token":"first","refresh_token":"second","expires_in":3600,"token_type":"bearer","scope":"test"}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(bodyText.toResponseBody()).build()
        }.build()
        val oauth = DesktopOAuth(PixivOAuthClient(config = PixivOAuthConfig.PIXIV_ANDROID, baseClient = client,
            verifierStore = DesktopOAuth.verifierStore))
        fun build() = DesktopNetwork(AccountStore(vault, invalid), { oauth }) { url ->
            challenge = url.toHttpUrl().queryParameter("code_challenge")
        }
        val origin = build()
        origin.authorize()
        assertNotNull(challenge)
        origin.connection.value.close()
        val callback = "pixiv://account/login?code=test%2Fcode%2B&via=login"
        val restored = build()
        val initial = restored.connection.value
        restored.completeAuthorization(callback)
        assertFalse(initial.isCurrent())
        assertEquals(42L, restored.state.value.active?.uid)
        assertTrue(restored.connection.value.premium)
        val reject = runCatching { restored.completeAuthorization(callback) }.exceptionOrNull()
        assertEquals(SignInProblem.NO_PENDING, (reject as? SignInFailure)?.problem)
        assertEquals(1, exchanges)
        restored.connection.value.close()
        val next = build()
        assertEquals(42L, next.state.value.active?.uid)
        assertEquals(1, next.state.value.accounts.size)
        next.logout()
        next.connection.value.close()
        assertNull(AccountStore(vault, invalid).loadAccount())
    }

    @Test fun failedBrowserStartAndUnsolicitedCallbacksDoNotTouchTheSession() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(18))
        val net = DesktopNetwork(store) { throw IOException("private-url") }
        suspend fun checkFailure(expected: SignInProblem, block: suspend () -> Unit) {
            val failure = runCatching { block() }.exceptionOrNull()
            assertEquals(expected, (failure as? SignInFailure)?.problem)
            assertFalse(failure.toString().contains("private"))
            assertEquals(18L, net.state.value.active?.uid)
            assertNull(store.consume())
        }
        try {
            checkFailure(SignInProblem.BROWSER) { net.authorize() }
            checkFailure(SignInProblem.CALLBACK) { net.completeAuthorization("pixiv://account/login?code=") }
            checkFailure(SignInProblem.NO_PENDING) { net.completeAuthorization("pixiv://account/login?code=private") }
        } finally {
            net.connection.value.close()
        }
    }

    @Test fun translationPresetsStayInTheActiveVaultAndLogoutClearsOnlyThatAccount() {
        val storage = MemoryVault()
        val invalid = folder.root.toPath().resolve("invalid")
        val first = AccountStore(storage, invalid)
        first.saveAccount(account(10))
        first.saveTranslation(10, "first")
        first.saveAccount(account(20))
        assertNull(first.translation(10))
        assertTrue(runCatching { first.saveTranslation(10, "other") }.isFailure)
        first.saveTranslation(20, "second")
        val reopened = AccountStore(storage, invalid)
        assertEquals("second", reopened.translation(20))
        reopened.clear()
        reopened.saveAccount(account(10))
        assertEquals("first", reopened.translation(10))
        reopened.saveAccount(account(20))
        assertNull(reopened.translation(20))
    }

    @Test fun reverseSearchKeyFollowsAccountAcrossRestartAndClearsOnLogout() {
        val storage = MemoryVault()
        val invalid = folder.root.toPath().resolve("invalid")
        val first = AccountStore(storage, invalid)
        first.saveAccount(account(10))
        first.saveSourceKey(10, "fixture-a")
        first.saveAccount(account(20))
        assertEquals("", first.sourceKey(10))
        assertTrue(runCatching { first.saveSourceKey(10, "other") }.isFailure)
        first.saveSourceKey(20, "fixture-b")
        val reopened = AccountStore(storage, invalid)
        assertEquals("fixture-b", reopened.sourceKey(20))
        reopened.clear()
        reopened.saveAccount(account(10))
        assertEquals("fixture-a", reopened.sourceKey(10))
        reopened.saveAccount(account(20))
        assertEquals("", reopened.sourceKey(20))
    }

    @Test fun restartConsumesVerifierOnceAndRejectsExpiredLogin() {
        val storage = MemoryVault()
        var clock = 0L
        fun newStore() = AccountStore(storage, folder.root.toPath().resolve("invalid")) { clock }
        newStore().begin("attempt")
        assertEquals("attempt", newStore().consume())
        assertNull(newStore().consume())
        newStore().begin("expired")
        clock = 610_000L
        assertNull(newStore().consume())
    }

    @Test fun unavailableKeyringNeverFallsBackToPlaintextOrRevivesLogout() {
        val storage = MemoryVault()
        val invalid = folder.root.toPath().resolve("invalid")
        val store = AccountStore(storage, invalid)
        store.saveAccount(account(1))
        storage.available = false
        store.clear()
        assertFalse(store.persistent)
        assertEquals(0L, Files.size(invalid))
        assertNull(AccountStore(storage, invalid).loadAccount())
    }

    @Test fun protectAndRestoreOnWindows() {
        org.junit.Assume.assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        val path = folder.root.toPath()
        val backend = requireNotNull(secretStorage(path))
        val clear = "fixture-for-local-storage-test"
        backend.write(clear.toByteArray())
        assertFalse(Files.readAllBytes(path.resolve("auth-profile")).decodeToString().contains(clear))
        assertEquals(clear, requireNotNull(secretStorage(path)?.read()).decodeToString())
    }

    @Test fun switchingAccountPinsCallsAndIsolatesCookies() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(1))
        store.saveCookie("pixiv-one", false)
        store.saveCookie("fanbox-one", true)
        store.saveAccount(account(2))
        val network = DesktopNetwork(store) {}
        val before = network.connection.value
        assertEquals(2L, before.uid)
        assertEquals("", before.fanboxCookie())
        network.activate(1)
        val after = network.connection.value
        assertFalse(before.isCurrent())
        assertTrue(after.isCurrent())
        assertEquals("pixiv-one", store.getCookie())
        assertEquals("fanbox-one", after.fanboxCookie())
        assertThrows(IOException::class.java) { before.fanboxCookie() }
        network.applyNetwork(Preferences(mirror = "mirror.example.org", proxyHost = "localhost", proxyPort = 1080))
        assertFalse(after.isCurrent())
        assertEquals("mirror.example.org", network.connection.value.network.imageHost)
        network.logout()
        assertEquals(2L, network.state.value.accounts.single().uid)
        assertNull(network.state.value.active)
        network.activate(2)
        assertEquals("", store.getCookie())
        assertEquals("", store.fanboxCookie())
    }

    @Test fun invalidOrUnsatisfiableRangeRestartsWithoutAppending() = runBlocking {
        for (code in listOf(416, 206)) {
            val ranges = mutableListOf<String?>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val range = req.header("Range")
                ranges.add(range)
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .apply { if (range != null) header("Content-Range", "bytes 2-4/8") }
                    .code(if (range != null) code else 200).message("OK")
                    .body((if (range != null) "bad" else "fresh").toResponseBody()).build()
            }.build()
            val bytes = java.io.ByteArrayOutputStream()
            PixivImages(client) { true }.stream("https://i.pximg.net/sample", 2) { buffer, size, total, partial ->
                assertFalse(partial)
                assertEquals(5, total)
                bytes.write(buffer, 0, size)
            }
            assertEquals(listOf("bytes=2-", null), ranges)
            assertEquals("fresh", bytes.toString())
        }
    }

    @Test fun imageHeadersHostRewritingSizeAndRanges() = runBlocking {
        val requests = mutableListOf<okhttp3.Request>()
        val client = OkHttpClient.Builder()
            .addInterceptor(ImageInterceptor("mirror.example.org"))
            .addInterceptor { chain ->
                val req = chain.request()
                requests.add(req)
                val range = req.header("Range") != null
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .apply { if (range) header("Content-Range", "bytes 2-4/5") }
                    .code(if (range) 206 else 200).message("OK").body("abc".toResponseBody()).build()
            }.build()
        val images = PixivImages(client) { true }
        val image = "https://i.pximg.net/sample.png"
        assertEquals("abc", images.read(image).decodeToString())
        assertEquals("mirror.example.org", requests.first().url.host)
        assertEquals("https://app-api.pixiv.net/", requests.first().header("Referer"))
        assertNull(requests.first().header("Authorization"))
        assertNull(requests.first().header("Cookie"))
        images.stream("https://img-comic.pximg.net/sample", 2) { _, length, total, partial ->
            assertTrue(partial)
            assertEquals(5L, total)
            assertEquals(3, length)
        }
        assertEquals("https://comic.pixiv.net/", requests.last().header("Referer"))
        assertEquals("bytes=2-", requests.last().header("Range"))
        assertTrue(runCatching { images.read(image, 2) }.exceptionOrNull() is IOException)
        assertTrue(runCatching { images.read("https://example.org/i.pximg.net") }.isFailure)
    }
}
