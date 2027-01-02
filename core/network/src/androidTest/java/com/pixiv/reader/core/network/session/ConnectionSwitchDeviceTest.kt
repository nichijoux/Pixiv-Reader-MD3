package com.pixiv.reader.core.network.session

import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.network.di.NetworkModule
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.network.translate.toJson
import com.pixiv.reader.testing.ConnectionSamples
import com.tencent.mmkv.MMKV
import java.io.IOException
import java.net.Proxy
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.UUID
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class ConnectionSwitchDeviceTest {
    @Test fun savingSystemModePublishesTheMirrorAndRestoresItAfterReopening() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        MMKV.initialize(context)
        val id = "network-settings-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            fun reopen() = PixivRepository(
                NetworkModule.provideSessionManager(NetworkModule.provideSessionStore(storage)),
                MmkvVerifierStore(storage), SessionEvents(), storage,
            )
            val repository = reopen()
            val expected = NetworkForm("mirror.example")
            repository.saveNetwork(ConnectionSamples.http.form())
            val update = async(start = CoroutineStart.UNDISPATCHED) {
                repository.networkSettings.first { it.form() != ConnectionSamples.http.form() }
            }
            repository.saveNetwork(expected)
            assertEquals(expected, withTimeout(5_000) { update.await() }.form())
            val restored = reopen()
            assertEquals(expected, restored.networkSettings.value.form())
            assertThrows(IllegalArgumentException::class.java) {
                repository.applyNetwork(NetworkSettings(expected.copy(imageHost = "https://invalid.example")))
            }
            assertEquals(expected, repository.networkSettings.value.form())
            restored.saveNetwork(NetworkForm())
            assertEquals(NetworkForm(), reopen().networkSettings.value.form())
            repository.saveNetwork(NetworkForm())
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun legacyTranslationFollowsItsOriginalOwnerAndOldSavesAreRejected() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "translation-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            val old = TranslationSettings(llmApiKey = "synthetic-82", llmModel = "a")
            storage.encode("pixiv_translation_v1", TranslationSettings.toJson(old))
            val store = NetworkModule.provideSessionStore(storage)
            store.saveAccount(ConnectionSamples.account(41))
            store.saveAccount(ConnectionSamples.account(82))
            val session = NetworkModule.provideSessionManager(store)
            val repository = PixivRepository(session, MmkvVerifierStore(storage), SessionEvents(), storage)
            val original = NetworkModule.provideTextTranslator(repository)
            assertEquals(old, original.settings.value)
            check(session.switchAccount(41))
            repository.accountChanged()
            val second = NetworkModule.provideTextTranslator(repository)
            assertEquals(TranslationSettings(), second.settings.value)
            second.applySettings(TranslationSettings(llmModel = "b"))
            check(session.switchAccount(82))
            repository.accountChanged()
            val restored = NetworkModule.provideTextTranslator(repository)
            assertNotSame(original, restored)
            assertEquals(old, restored.settings.value)
            assertThrows(kotlinx.coroutines.CancellationException::class.java) {
                original.applySettings(TranslationSettings(llmModel = "stale"))
            }
            val reopened = PixivRepository(NetworkModule.provideSessionManager(store),
                MmkvVerifierStore(storage), SessionEvents(), storage)
            assertEquals(old, NetworkModule.provideTextTranslator(reopened).settings.value)
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun unaffiliatedLegacyKeysCannotBeClaimedByTheNextLogin() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "translation-guest-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            val data = TranslationSettings.toJson(TranslationSettings(llmModel = "previous"))
            storage.encode("pixiv_translation_v1", data)
            val store = NetworkModule.provideSessionStore(storage)
            fun reopen() = NetworkModule.provideTextTranslator(PixivRepository(
                NetworkModule.provideSessionManager(store), MmkvVerifierStore(storage), SessionEvents(), storage,
            ))
            assertEquals(TranslationSettings(), reopen().settings.value)
            store.saveAccount(ConnectionSamples.account(41))
            assertEquals(TranslationSettings(), reopen().settings.value)
            assertEquals(data, storage.decodeString("pixiv_translation_v1"))
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun restoredProfileSharesAccountChangesAndVerifierSurvivesOnce() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "profile-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            fun restore() = NetworkModule.provideSessionManager(NetworkModule.provideSessionStore(storage))
            ConnectionSamples.assertAccountChanges(restore())
            assertEquals(listOf(82L), restore().savedAccounts().map { it.id })
            MmkvVerifierStore(storage).save("one-attempt")
            assertEquals("one-attempt", MmkvVerifierStore(storage).load())
            MmkvVerifierStore(storage).clear()
            assertEquals(null, MmkvVerifierStore(storage).load())
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun browserLoginRegistrationAndWebOnlyRemainSeparateAcrossRestart() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "login-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        var clock = 5000L
        try {
            fun reopen() = MmkvVerifierStore(storage) { clock }
            val session = NetworkModule.provideSessionManager(NetworkModule.provideSessionStore(storage))
            val attempts = reopen()
            val oauth = PixivRepository(session, attempts, SessionEvents(), storage).pixivApi.oauth
            val uri = "pixiv://account/login?code=sample%2Fcode%2B"
            val url = attempts.start(0, false, oauth::startLoginUrl)
            assertEquals(true, url.contains("code_challenge="))
            assertEquals(null, reopen().reply(0, "$uri&%63ode=repeat"))
            val result = reopen().reply(0, uri) as LoginReply.Exchange
            assertEquals("sample/code+", result.code)
            assertEquals(null, reopen().reply(0, uri))
            attempts.start(0, false, oauth::startProvisionalAccountUrl)
            assertEquals(LoginReply.Denied, reopen().reply(0, "pixiv://account/login?error=access_denied"))
            attempts.start(41, true, oauth::startLoginUrl)
            assertEquals(LoginReply.Web, reopen().reply(41, uri))
            attempts.start(41, true, oauth::startLoginUrl)
            assertEquals(null, reopen().reply(82, uri))
            assertEquals(null, reopen().reply(41, uri))
            attempts.start(0, false, oauth::startLoginUrl)
            clock += 600_001
            assertEquals(LoginReply.Missing, reopen().reply(0, uri))
            assertEquals(null, reopen().load())
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun unknownAgeMustNotAuthorizeAfterRestart() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "expired-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            storage.encode("pkce_verifier", "obsolete")
            assertEquals(null, MmkvVerifierStore(storage).load())
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun changedWebSessionCannotReviveOldIllustrationGuards() = runBlocking {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "web-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            val session = NetworkModule.provideSessionManager(NetworkModule.provideSessionStore(storage))
            val repository = PixivRepository(session, MmkvVerifierStore(storage), SessionEvents(), storage)
            val app = repository.interactionVersion()
            val stale = repository.webSessionGuard()
            var fanbox = ""
            ConnectionSamples.assertSiteChanges({ site ->
                when (site) {
                    WebSite.PIXIV -> repository.siteVersion(site, session.cookie())
                    WebSite.FANBOX -> repository.siteVersion(site, fanbox)
                }
            }, { site, value ->
                when (site) {
                    WebSite.PIXIV -> storage.encode("web_cookie", value)
                    WebSite.FANBOX -> fanbox = value
                }
            })
            assertEquals(false, stale())
            assertEquals(app, repository.interactionVersion())
            val current = repository.webSessionGuard()
            assertEquals(true, current())
            repository.applyNetwork(ConnectionSamples.socks)
            assertEquals(false, current())
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun restoredAccountsAndConnectionsFollowCommonSequence() = runBlocking {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "revisions-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            val store = NetworkModule.provideSessionStore(storage)
            store.saveAccount(ConnectionSamples.account(41))
            store.saveAccount(ConnectionSamples.account(82))
            val session = NetworkModule.provideSessionManager(store)
            val repository = PixivRepository(session, MmkvVerifierStore(storage), SessionEvents(), storage)
            val first = repository.pixivApi
            val original = session.snapshot()
            ConnectionSamples.assertConnections({ repository.revision }, { settings ->
                repository.applyNetwork(settings)
                val late = runCatching {
                    first.refresher.refreshAndGetBearerBlocking("obsolete", original)
                }
                assertEquals(true, late.exceptionOrNull() is IOException)
                assertEquals(82L, session.loggedInUid)
            }, { uid ->
                if (session.switchAccount(uid)) repository.accountChanged()
            }, {
                session.logout()
                repository.accountChanged()
            })
            assertEquals(0L, session.loggedInUid)
            assertEquals(listOf(41L), session.savedAccounts().map { it.id })
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    @Test fun switchRebuildsClientsWithoutReplacingTheSession() {
        MMKV.initialize(InstrumentationRegistry.getInstrumentation().targetContext)
        val id = "network-test-${UUID.randomUUID()}"
        val storage = MMKV.mmkvWithID(id)
        try {
            val session = NetworkModule.provideSessionManager(NetworkModule.provideSessionStore(storage))
            fun create() = PixivRepository(session, MmkvVerifierStore(storage), SessionEvents(), storage)
            val repository = create()
            repository.applyNetwork(ConnectionSamples.http)
            val first = repository.pixivApi
            val images = repository.imageClient
            assertEquals(Proxy.Type.HTTP, images.proxy?.type())
            repository.applyNetwork(ConnectionSamples.socks)
            assertNotSame(first, repository.pixivApi)
            assertNotSame(images, repository.imageClient)
            assertSame(session, repository.pixivApi.session)
            assertEquals(Proxy.Type.SOCKS, repository.imageClient.proxy?.type())
            assertEquals(Proxy.Type.HTTP, images.proxy?.type())
            assertEquals("one.example.org", imageHost(images))
            assertEquals("two.example.org", imageHost(repository.imageClient))
            val active = repository.pixivApi
            val invalid = ConnectionSamples.socks.copy(proxyPort = "65536")
            assertThrows(IllegalArgumentException::class.java) { repository.applyNetwork(invalid) }
            assertSame(active, repository.pixivApi)
            assertEquals(ConnectionSamples.socks, create().settings)
        } finally {
            storage.close()
            MMKV.removeStorage(id)
        }
    }

    // 在生产镜像拦截器之后直接返回响应，不发起网络连接。
    private fun imageHost(client: OkHttpClient): String {
        val offline = client.newBuilder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("".toResponseBody()).build()
        }.build()
        val request = Request.Builder().url("https://i.pximg.net/test.jpg").build()
        return offline.newCall(request).execute().use { it.request.url.host }
    }
}
