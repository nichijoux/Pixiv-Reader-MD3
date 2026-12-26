package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.feed.trustedCursor
import com.pixiv.reader.core.network.download.PixivImages
import com.pixiv.reader.core.network.model.work
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.Tag
import java.nio.charset.CharacterCodingException
import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthConfig
import com.pixiv.api.auth.DesktopOAuth
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.AccountResponse
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.security.MessageDigest
import java.util.Base64
import com.pixiv.api.model.User
import com.pixiv.api.network.AppApi
import com.pixiv.api.network.ImageInterceptor
import com.pixiv.api.network.PixivWebApi
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.SignInFailure
import com.pixiv.reader.shared.SignInProblem
import com.pixiv.reader.shared.Work
import com.pixiv.reader.testing.ConnectionSamples
import com.pixiv.reader.core.network.session.WebSite
import com.pixiv.reader.testing.DocumentSamples
import com.pixiv.reader.core.network.translate.LlmPreset
import com.pixiv.reader.core.network.translate.TranslationSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import com.pixiv.reader.testing.DownloadSamples
import org.junit.rules.TemporaryFolder
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.net.Proxy
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DesktopNetworkTest {
    @Test fun declaredRangesAndBodySizesMustBothAgree() = runBlocking {
        for ((code, length, range) in listOf(
            Triple(200, 7L, null), Triple(206, 7L, "bytes 3-8/9"), Triple(206, -1L, "bytes 3-4/5"),
        )) {
            val requests = mutableListOf<String?>()
            val body = object : okhttp3.ResponseBody() {
                override fun contentType() = null
                override fun contentLength() = length
                override fun source() = okio.Buffer().writeUtf8("abc")
            }
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                requests.add(chain.request().header("Range"))
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("offline")
                    .apply { if (range != null) header("Content-Range", range) }.code(code).body(body).build()
            }.build()
            var received = 0
            val failed = runCatching {
                PixivImages(client) { true }.stream(DownloadSamples.url, 3) { _, size, _, _ -> received += size }
            }
            assertTrue(failed.exceptionOrNull() is IOException)
            assertEquals(if (code == 200) 3 else 0, received)
            assertEquals(listOf("bytes=3-"), requests)
        }
    }

    @Test fun sharedInterruptedWriteNeverReturnsSuccess() = runBlocking {
        val data = DownloadSamples.interrupted
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("offline")
                .code(200).body(data.toResponseBody()).build()
        }.build()
        val bytes = java.io.ByteArrayOutputStream()
        val failure = runCatching {
            PixivImages(client) { true }.stream(DownloadSamples.url, 0) { chunk, count, _, _ ->
                bytes.write(chunk, 0, count)
                throw kotlinx.coroutines.CancellationException()
            }
        }
        assertTrue(failure.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertTrue(bytes.size() in 1 until data.size)
        assertArrayEquals(data.copyOf(bytes.size()), bytes.toByteArray())
    }

    @Test fun sharedOfflineTransfersUseTheRequestedOffsetOrReplaceIt() = runBlocking {
        for (sample in DownloadSamples.transfers) {
            val calls = mutableListOf<String?>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val first = calls.isEmpty()
                calls.add(req.header("Range"))
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1).message("offline")
                    .apply { if (first) sample.range?.let { header("Content-Range", it) } }
                    .code(if (first) sample.code else 200)
                    .body((if (first) sample.body else "fresh").toResponseBody()).build()
            }.build()
            val bytes = java.io.ByteArrayOutputStream()
            PixivImages(client) { true }.stream(DownloadSamples.url, 3) { data, size, _, partial ->
                if (partial) bytes.write("abc".toByteArray())
                bytes.write(data, 0, size)
            }
            assertEquals("bytes=3-", calls.first())
            if (sample.expected == "fresh") assertEquals(listOf("bytes=3-", null), calls)
            else assertEquals(1, calls.size)
            assertEquals(sample.expected, bytes.toString())
        }
    }

    @Test fun emptyCandidatesKeepPageNumbersAndCannotTurnPreviewsIntoOriginals() {
        val art = Illust(15, page_count = 3, width = 1600, height = 900,
            meta_pages = DownloadSamples.mixedPages.map { (large, medium, original) ->
                com.pixiv.api.model.MetaPage(image_urls = if (large == null) null else
                    com.pixiv.api.model.ImageUrls(large = large, medium = medium, original = original))
            })
        val work = art.work()
        assertEquals(DownloadSamples.expectedDisplay, work.pages)
        assertEquals(DownloadSamples.expectedOriginal, work.originals)
        assertEquals(1600 to 900, work.width to work.height)
    }

    @Test fun sharedPreviewAndOriginalKeepTheirPageAndSize() {
        val item = Illust(9, page_count = 1, width = 300, height = 480,
            image_urls = com.pixiv.api.model.ImageUrls(large = DownloadSamples.preview),
            meta_single_page = com.pixiv.api.model.MetaSinglePage(DownloadSamples.url)).work()
        assertEquals(DownloadSamples.preview, item.pages.single())
        assertEquals(DownloadSamples.url, item.originals.single())
        assertEquals(300 to 480, item.width to item.height)
    }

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

    @Test fun detailSearchUsesOriginalTagsWhileNovelCardsKeepTheTranslations() {
        val tags = listOf(Tag("灯塔", "Lighthouse"), Tag(" ", "海景"), Tag(null, "Ocean"), Tag())
        val novel = Novel(id = 42, tags = tags).work()
        val image = Illust(id = 42, tags = tags).work()
        assertEquals(listOf("灯塔", "海景", "Ocean"), novel.tags)
        assertEquals(novel.tags, image.tags)
        assertEquals(listOf("Lighthouse", "海景", "Ocean"), novel.cardTags)
    }

    @Test fun localTextDecodesUtf8AndGb18030AndRejectsTruncatedInput() = runBlocking {
        val network = DesktopNetwork(AccountStore(null, folder.root.resolve("invalid").toPath())) {}
        network.connection.value.use {
            for (extension in listOf("txt", "md")) {
                val file = folder.newFile("sample.$extension")
                suspend fun read(bytes: ByteArray): String {
                    file.writeBytes(bytes)
                    return network.sources.books.read(0, file.absolutePath, 0).document.fullText
                }
                with(DocumentSamples) {
                    assertEquals(text, read(utf8))
                    assertEquals(text, read(bom))
                    assertEquals(text, read(gb18030))
                    assertTrue(runCatching { read(truncated) }.exceptionOrNull() is CharacterCodingException)
                    assertEquals(text, read(utf8))
                }
            }
        }
    }

    @Test fun shorteningConvertedTextDoesNotMoveOriginalAnchorsOrCacheLocalReplacements() = runBlocking {
        val network = DesktopNetwork(AccountStore(null, folder.root.resolve("invalid").toPath())) {}
        network.connection.value.use {
            val file = folder.newFile("change.txt")
            val books = network.sources.books
            file.writeText(DocumentSamples.chapters)
            val display = books.read(0, file.absolutePath, 1).document
            assertEquals(DocumentSamples.chapters, display.fullText)
            assertEquals(com.pixiv.reader.core.novel.model.NovelBlock.Paragraph(DocumentSamples.converted, 700, 704),
                display.blocks[140])
            assertEquals(5, display.blocks[1].startChar)
            file.writeText("换了正文")
            assertEquals("换了正文", books.read(0, file.absolutePath, 1).document.fullText)
        }
    }

    @Test fun sharedTextUsesFirstSupportedIntentIncludingReaderAndDownloads() {
        assertEquals(com.pixiv.reader.shared.Destination.Reader(42),
            resolvePixivLink("pixiv://reader/0 pixiv://reader/42 https://pixiv.net/i/43"))
        assertEquals(com.pixiv.reader.shared.Destination.Downloads,
            resolvePixivLink("pixiv://account/login?code=fake pixiv://downloads/ pixiv://illust/12"))
    }

    @Test fun mangaAndEncodedTagsKeepTheirNativeDestinations() {
        assertEquals(com.pixiv.reader.shared.Destination.Listing(Query(Feed.MANGA_SERIES, id = 12)),
            resolvePixivLink("pixiv://manga_series/12"))
        assertEquals(com.pixiv.reader.shared.Destination.Listing(Query(Feed.SEARCH, text = "C++ / 星")),
            resolvePixivLink("pixiv://tag/C+%2B%20%2F%20%E6%98%9F"))
    }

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

    @Test fun restoredProfileSharesAccountChangesAndVerifierSurvivesOnce() {
        val vault = MemoryVault()
        fun reopen() = AccountStore(vault, folder.root.toPath().resolve("invalid"))
        ConnectionSamples.assertAccountChanges(com.pixiv.api.auth.SimpleSessionManager(reopen()).apply { restore() })
        assertEquals(listOf(82L), reopen().loadAccounts().map { it.user?.id })
        reopen().begin("one-attempt")
        assertEquals("one-attempt", reopen().consume())
        assertNull(reopen().consume())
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

    @Test fun cancellingBrowserDoesNotLeaveAnAttemptForTheNextLogin() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        val network = DesktopNetwork(store) { throw kotlinx.coroutines.CancellationException("cancelled") }
        try {
            assertTrue(runCatching { network.authorize(create = true) }.exceptionOrNull() is
                kotlinx.coroutines.CancellationException)
            assertTrue(store.consume() == null)
        } finally {
            network.connection.value.close()
        }
    }

    @Test fun denialConsumesOnlyThePendingAttemptWithoutChangingTheAccount() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(41))
        val network = DesktopNetwork(store) {}
        try {
            network.authorize()
            val initial = network.state.value
            suspend fun denied() = runCatching {
                network.completeAuthorization("pixiv://account/login?error=access_denied")
            }.exceptionOrNull() as? SignInFailure
            assertEquals(SignInProblem.DENIED, denied()?.problem)
            assertEquals(SignInProblem.NO_PENDING, denied()?.problem)
            assertNull(store.consume())
            assertEquals(initial, network.state.value)
        } finally {
            network.connection.value.close()
        }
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

    @Test fun translationActionsCannotResumeAfterReturningToTheSameAccount() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("model"))
        store.saveAccount(account(41))
        store.saveAccount(account(82))
        val network = DesktopNetwork(store) {}
        try {
            val old = network.connection.value.translations
            old.savePreset(LlmPreset(" Demo ", "https://one.invalid", model = "first"))
            old.savePreset(LlmPreset("DEMO", "https://two.invalid", model = "last"))
            assertEquals(listOf("last"), old.settings.value.llmPresets.map { it.model })
            network.activate(41)
            assertEquals(TranslationSettings(), network.connection.value.translations.settings.value)
            network.activate(82)
            assertTrue(runCatching { old.listModels("invalid", "") }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
            assertTrue(runCatching { old.deletePreset("demo") }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
            val restored = network.connection.value.translations
            assertEquals("last", restored.settings.value.llmPresets.single().model)
            restored.deletePreset(" demo ")
            assertTrue(restored.settings.value.llmPresets.isEmpty())
        } finally {
            network.connection.value.close()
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

    @Test fun languageChangesFollowTheOriginalSystemRegionWithoutReplacingTheConnection() {
        val before = com.pixiv.api.network.PixivLang.code
        val previous = java.util.Locale.getDefault()
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("language"))
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("zh-Hant-HK"))
        try {
            val network = DesktopNetwork(store) {}
            try {
                val original = network.connection.value
                java.util.Locale.setDefault(java.util.Locale.JAPAN)
                for ((key, expected) in listOf("zh" to "zh-CN", "en" to "en", "zh-TW" to "zh-TW",
                    "ja" to "ja", "system" to "zh-TW")) {
                    network.applyNetwork(Preferences(language = key))
                    assertEquals(expected, com.pixiv.api.network.PixivLang.code)
                    assertSame(original, network.connection.value)
                }
            } finally {
                network.connection.value.close()
            }
        } finally {
            java.util.Locale.setDefault(previous)
            com.pixiv.api.network.PixivLang.code = before
        }
    }

    @Test fun invalidConfigurationCannotChangeLanguageOrConnection() {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        val network = DesktopNetwork(store) {}
        val before = com.pixiv.api.network.PixivLang.code
        try {
            network.applyNetwork(Preferences(language = "en"))
            val original = network.connection.value
            assertThrows(IllegalArgumentException::class.java) {
                network.applyNetwork(Preferences(language = "ja", mirror = "https://invalid.example/"))
            }
            assertSame(original, network.connection.value)
            assertEquals("en", com.pixiv.api.network.PixivLang.code)
        } finally {
            com.pixiv.api.network.PixivLang.code = before
            network.connection.value.close()
        }
    }

    @Test fun restoredAccountsAndConnectionsFollowCommonSequence() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(ConnectionSamples.account(41))
        store.saveAccount(ConnectionSamples.account(82))
        val network = DesktopNetwork(store) {}
        val original = network.sources
        try {
            ConnectionSamples.assertConnections({ network.connection.value.revision }, { settings ->
                network.applyNetwork(Preferences(
                    proxyHost = settings.proxyHost, proxyPort = settings.proxyPort.toInt(),
                    mirror = settings.imageHost, socks = settings.proxyMode == "socks",
                ))
                assertSame(original, network.sources)
            }, network::activate, network::logout)
            assertFalse(original.isCurrent())
            assertNull(network.state.value.active)
        } finally {
            network.connection.value.close()
        }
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

    @Test fun sitesAdvanceIndependentlyEvenWhenRestoringTheOriginalValue() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(ConnectionSamples.account(41))
        val network = DesktopNetwork(store) {}
        val initial = network.connection.value
        val first = initial.web
        try {
            ConnectionSamples.assertSiteChanges({ site ->
                val current = network.state.value
                if (site == WebSite.PIXIV) current.webVersion else current.fanboxVersion
            }, { site, value -> network.setWebCookie(value, site == WebSite.FANBOX) })
            assertSame(initial, network.connection.value)
            assertFalse(first.lifetime.active)
            assertEquals("", initial.webCookie())
            assertEquals("sample", initial.fanboxCookie())
        } finally {
            initial.close()
        }
    }

    @Test fun cookieChangesInvalidateOnlyTheirSiteAndKeepDownloadsConnected() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(1))
        val network = DesktopNetwork(store) {}
        val original = network.connection.value
        val fanbox = original.catalog.fanbox
        val comic = original.catalog.comics
        try {
            network.setWebCookie("PHPSESSID=fixture", false)
            assertSame(original, network.connection.value)
            assertSame(fanbox, original.catalog.fanbox)
            assertEquals("PHPSESSID=fixture", original.webCookie())
            network.setWebCookie("fanbox-only", true)
            val changed = original.catalog.fanbox
            assertNotSame(fanbox, changed)
            assertSame(comic, original.catalog.comics)
            assertSame(original, network.connection.value)
            assertEquals("fanbox-only", original.fanboxCookie())
            network.setWebCookie("  fanbox-only  ", true)
            assertSame(changed, original.catalog.fanbox)
            network.setWebCookie("", true)
            assertNull(original.catalog.fanbox.posts(null))
            assertEquals("PHPSESSID=fixture", original.webCookie())
            assertEquals(original.generation, network.state.value.generation)
        } finally {
            network.connection.value.close()
        }
    }

    @Test fun lateRequestsCannotCommitOrBorrowAnotherLoginAndNewCallsUseCurrentClients() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(2))
        store.saveAccount(account(1))
        val sessions = mutableListOf<SessionManager>()
        val calls = CopyOnWriteArrayList<String>()
        val started = CountDownLatch(4)
        val release = CountDownLatch(1)
        val network = DesktopNetwork(store, buildClients = { owner, config, invalid ->
            sessions += owner
            val clients = DesktopOAuth.buildClients(owner, config, invalid)
            val http = config.configure(OkHttpClient.Builder()).addInterceptor { chain ->
                val path = chain.request().url.encodedPath
                calls += path
                if (config.imageHost.isEmpty()) {
                    started.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                }
                val json = """{"illust":{"id":8,"title":"${config.imageHost}","user":{"id":1}}}"""
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body(json.toResponseBody()).build()
            }.build()
            val api = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(http)
                .addConverterFactory(GsonConverterFactory.create()).build().create(AppApi::class.java)
            val images = clients.imageClient.newBuilder().addInterceptor { chain ->
                val host = chain.request().url.host
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body(host.toResponseBody()).build()
            }.build()
            clients.copy(appApi = api, imageClient = images)
        }) {}
        val sources = network.sources
        val catalog = sources.catalog
        val work = Work(8, Kind.ILLUST, "seed", Creator(1, "author"))
        val initial = sessions.single()
        val token = initial.snapshot()
        val first = network.state.value
        try {
            val read = async { runCatching { catalog.detail(work) } }
            val details = MutableStateFlow(emptyMap<Long, SeriesDetailInfo>())
            val series = async { catalog.fillSeries(details, listOf(1L), true) }
            val post = async { runCatching { catalog.post(work, "fixture", null) } }
            val bookmark = async { runCatching { catalog.bookmark(work, true) } }
            withContext(kotlinx.coroutines.Dispatchers.IO) { assertTrue(started.await(5, TimeUnit.SECONDS)) }
            for (settings in listOf(ConnectionSamples.http, ConnectionSamples.socks)) {
                network.applyNetwork(Preferences(
                    proxyHost = settings.proxyHost, proxyPort = settings.proxyPort.toInt(),
                    mirror = settings.imageHost, socks = settings.proxyMode == "socks",
                ))
                assertEquals(settings.build(), sources.connection.network)
            }
            val active = sources.connection
            assertThrows(IllegalArgumentException::class.java) {
                network.applyNetwork(Preferences(proxyHost = "localhost", proxyPort = 65536))
            }
            assertSame(active, sources.connection)
            release.countDown()
            assertTrue(read.await().isFailure)
            series.await()
            assertTrue(details.value.isEmpty())
            assertTrue(post.await().isFailure)
            assertTrue(bookmark.await().isFailure)
            assertFalse(initial.applyTokenRefresh(token, "late", "late", 1))
            assertFalse(initial.logoutIfCurrent(token))
            assertEquals("sample", store.loadAccount()?.access_token)
            assertSame(sources, network.sources)
            assertEquals(first.generation, network.state.value.generation)
            assertEquals(first.connectionVersion + 2, network.state.value.connectionVersion)
            assertEquals(Proxy.Type.SOCKS, sources.connection.clients.imageClient.proxy?.type())
            assertEquals("two.example.org", catalog.detail(work).title)
            assertEquals("two.example.org", sources.media.read("https://i.pximg.net/test.jpg").decodeToString())
            assertEquals(1, calls.count { it.endsWith("/comment/add") })
            assertEquals(1, calls.count { it.endsWith("/bookmark/add") })
            assertEquals(2, calls.count { it.endsWith("/detail") })
            assertEquals(1, calls.count { it.endsWith("/novel/series") })
            network.activate(2)
            assertFalse(sources.isCurrent())
            assertNotSame(sources, network.sources)
            assertTrue(runCatching { catalog.detail(work) }.isFailure)
            assertTrue(runCatching { catalog.post(work, "old", null) }.isFailure)
            assertEquals(5, calls.size)
            network.applyNetwork(Preferences(), first.generation)
            assertEquals("two.example.org", network.sources.connection.network.imageHost)
            network.logout()
            assertNull(network.state.value.active)
            assertEquals(1L, network.state.value.accounts.single().uid)
        } finally {
            release.countDown()
            network.connection.value.close()
        }
    }

    @Test fun changingWebCookieRejectsEvenNonCancellableLateResultsWithoutInterruptingOtherCalls() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(9))
        val network = DesktopNetwork(store) {}
        val connection = network.connection.value
        val web = connection.web
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        try {
            val normal = async { connection.request { finish.await(); "app" } }
            val old = async {
                runCatching {
                    connection.request {
                        web.request {
                            started.complete(Unit)
                            withContext(NonCancellable) { finish.await() }
                            "old"
                        }
                    }
                }
            }
            withTimeout(5_000) { started.await() }
            network.setWebCookie("fanbox", true)
            assertSame(web, connection.web)
            assertTrue(web.lifetime.active)
            val fanbox = connection.fanbox
            network.setWebCookie("csrf_token=fixture", false)
            assertEquals("fixture", connection.web.request { it })
            network.setWebCookie("", false)
            assertNull(connection.web.request { it })
            assertSame(fanbox, connection.fanbox)
            assertFalse(web.lifetime.active)
            finish.complete(Unit)
            assertTrue(old.await().exceptionOrNull() is IOException)
            assertEquals("app", normal.await())
            assertEquals(0L, network.state.value.connectionVersion)
            assertEquals(2L, network.state.value.webVersion)
            assertEquals(1L, network.state.value.fanboxVersion)
        } finally {
            finish.complete(Unit)
            network.connection.value.close()
        }
    }

    @Test fun onlyPixivWebDependentBooksExpireWhenCookiesChange() = runBlocking {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(9))
        val pages = CopyOnWriteArrayList<String>()
        val network = DesktopNetwork(store, buildClients = { owner, config, invalid ->
            val clients = DesktopOAuth.buildClients(owner, config, invalid)
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url
                val body = when (url.encodedPath) {
                    "/v2/novel/detail" -> """{"novel":null}"""
                    "/webview/v2/novel" -> {
                        val id = requireNotNull(url.queryParameter("id"))
                        pages += id
                        if (id == "1" && pages.count { it == id } == 1) "<main><p>old[uploadedimage:7]</p></main>"
                        else "<main><p>new-$id</p></main>"
                    }
                    "/ajax/novel/1" -> """{"body":{"textEmbeddedImages":{"7":{"url":"https://i.pximg.net/7.jpg"}}}}"""
                    else -> throw IOException("Unexpected fixture route")
                }
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body(body.toResponseBody()).build()
            }.build()
            val server = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(http)
                .addConverterFactory(GsonConverterFactory.create()).build()
            clients.copy(appApi = server.create(AppApi::class.java), webApi = server.create(PixivWebApi::class.java))
        }) {}
        try {
            val books = network.sources.books
            val illustrated = books.read(1, "")
            val plain = books.read(2, "")
            assertTrue(illustrated.document.fullText.contains("old"))
            assertEquals("https://i.pximg.net/7.jpg", illustrated.document.blocks
                .filterIsInstance<com.pixiv.reader.core.novel.model.NovelBlock.Image>().single().url)
            network.setWebCookie("site", true)
            assertSame(illustrated, books.read(1, ""))
            assertSame(plain, books.read(2, ""))
            network.setWebCookie("csrf_token=fixture", false)
            assertTrue(books.read(1, "").document.fullText.contains("new-1"))
            assertSame(plain, books.read(2, ""))
            assertEquals(listOf("1", "2", "1"), pages.toList())
        } finally {
            network.connection.value.close()
        }
    }

    private suspend fun delayedLogin(
        change: suspend (DesktopNetwork) -> Unit,
        verify: suspend (DesktopNetwork, AccountStore) -> Unit,
    ) = coroutineScope {
        val store = AccountStore(MemoryVault(), folder.root.toPath().resolve("invalid"))
        store.saveAccount(account(9))
        store.saveAccount(account(7))
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            started.complete(Unit)
            check(release.await(8, TimeUnit.SECONDS))
            val body = """{"user":{"id":"7","account":"local","name":"Fixture"},
                "access_token":"new","refresh_token":"fixture","expires_in":3600,"token_type":"bearer","scope":"test"}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(body.toResponseBody()).build()
        }.build()
        val oauth = DesktopOAuth(PixivOAuthClient(config = PixivOAuthConfig.PIXIV_ANDROID, baseClient = client,
            verifierStore = DesktopOAuth.verifierStore))
        val network = DesktopNetwork(store, { oauth }) {}
        try {
            val result = async { runCatching { network.loginWithToken("fixture") }.exceptionOrNull() }
            withTimeout(5_000) { started.await() }
            withTimeout(4_000) { change(network) }
            release.countDown()
            assertEquals(SignInProblem.SESSION, (result.await() as? SignInFailure)?.problem)
            verify(network, store)
        } finally {
            release.countDown()
            network.connection.value.close()
        }
    }

    @Test fun lateLoginCannotReplaceSessionAndNewLoginIsolatesTheSameUid() = runBlocking {
        var first = 0L
        delayedLogin({ network ->
            first = network.state.value.generation
            network.applyNetwork(Preferences(mirror = "images.example.org"))
        }) { network, store ->
            assertEquals(first, network.state.value.generation)
            assertEquals("sample", store.loadAccount()?.access_token)
            val prior = network.connection.value
            network.loginWithToken("fixture")
            assertEquals(7L, network.connection.value.uid)
            assertTrue(network.state.value.generation > first)
            assertFalse(prior.isCurrent())
            assertEquals("new", store.loadAccount()?.access_token)
        }
    }

    @Test fun switchingOrLoggingOutPreemptsPendingLogin() = runBlocking {
        delayedLogin({ it.activate(9) }) { network, store ->
            assertEquals(9L, network.state.value.active?.uid)
            assertEquals(9L, store.loadAccount()?.user?.id)
        }
        delayedLogin({ it.logout() }) { network, store ->
            assertNull(network.state.value.active)
            assertNull(store.loadAccount())
            assertEquals(9L, network.state.value.accounts.single().uid)
        }
    }

    @Test fun imageBytesArrivingAfterConnectionChangeAreNeverWritten() = runBlocking {
        var current = true
        val body = object : okhttp3.ResponseBody() {
            override fun contentType() = null
            override fun contentLength() = 4L
            override fun source() = object : okio.ForwardingSource(okio.Buffer().writeUtf8("late")) {
                override fun read(sink: okio.Buffer, byteCount: Long): Long {
                    current = false
                    return super.read(sink, byteCount)
                }
            }.buffer()
        }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(body).build()
        }.build()
        var written = 0
        val error = runCatching {
            PixivImages(client) { current }.stream("https://i.pximg.net/sample", 0) { _, size, _, _ -> written += size }
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(0, written)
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
