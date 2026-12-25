package com.pixiv.reader.core.network.translate

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTranslatorCancellationTest {
    private fun Request.reply(content: String, status: Int = 200): Response = Response.Builder()
        .request(this)
        .protocol(Protocol.HTTP_1_1)
        .code(status)
        .message("mock")
        .body(content.toResponseBody("application/json".toMediaType()))
        .build()

    @Test fun lateModelSuccessAndFailureAreDiscardedAcrossConnections() = runBlocking {
        for (fail in listOf(false, true)) {
            val version = AtomicInteger(1)
            val started = CompletableDeferred<Unit>()
            val resume = CountDownLatch(1)
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                started.complete(Unit)
                check(resume.await(5, TimeUnit.SECONDS))
                if (fail) throw IOException("old")
                chain.request().reply("""{"data":[{"id":"old"}]}""")
            }.build()
            val translator = TextTranslator(client = client, connection = { version.get().toLong() })
            val result = async { translator.fetchLlmModels("https://fixture.invalid/v1", "") }
            try {
                withTimeout(5_000) { started.await() }
                version.addAndGet(2)
            } finally {
                resume.countDown()
            }
            assertTrue(runCatching { result.await() }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        }
    }

    @Test fun cancelledDraftTestDoesNotPersistOrPrimeTheCache() = runBlocking {
        val entered = CompletableDeferred<Call>()
        val resume = CountDownLatch(1)
        val writes = AtomicInteger()
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            entered.complete(chain.call())
            check(resume.await(5, TimeUnit.SECONDS))
            chain.request().reply("""[[["ok","source",null,null,1]]]""")
        }.build()
        val translator = TextTranslator(client = client, persistSettings = { writes.incrementAndGet() })
        val original = translator.settings.value
        val task = async { translator.testTranslation(original.copy(llmModel = "draft"), "source") }
        try {
            val call = withTimeout(5_000) { entered.await() }
            task.cancel()
            withTimeout(5_000) { while (!call.isCanceled()) delay(10) }
        } finally {
            resume.countDown()
            task.cancelAndJoin()
        }
        assertEquals(original, translator.settings.value)
        assertEquals(0, writes.get())
        assertEquals("ok", translator.translate("source").getOrThrow())
        assertEquals(2, calls.get())
    }

    @Test
    fun cancellationStopsActiveCallWithoutWaitingForResponse() = runBlocking {
        val entered = CompletableDeferred<Call>()
        val release = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            entered.complete(chain.call())
            release.await(10, TimeUnit.SECONDS)
            throw IOException("aborted")
        }.build()
        val translator = TextTranslator(client = client)
        val job = async { translator.translate("test", overrideSettings = TranslationSettings()) }
        try {
            val call = withTimeout(5_000) { entered.await() }
            job.cancel()
            withTimeout(5_000) { while (!call.isCanceled()) delay(10) }
            assertTrue(call.isCanceled())
        } finally {
            release.countDown()
            job.cancelAndJoin()
        }
        assertTrue(job.isCancelled)
    }

    @Test
    fun failedMicrosoftRefreshDoesNotKeepRejectedCredentialAndRetryRecovers() = runBlocking {
        val authCalls = AtomicInteger()
        val expiredUses = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            when (request.url.host) {
                "edge.microsoft.com" -> when (authCalls.incrementAndGet()) {
                    1 -> request.reply("first")
                    2 -> throw IOException("temporary failure")
                    else -> request.reply("second")
                }
                "api-edge.cognitive.microsofttranslator.com" -> when (request.header("Authorization")) {
                    "Bearer first" -> {
                        expiredUses.incrementAndGet()
                        request.reply("{}", 401)
                    }
                    "Bearer second" -> request.reply("""[{"translations":[{"text":"ok"}]}]""")
                    else -> error("Unexpected auth")
                }
                else -> error("Unexpected host")
            }
        }.build()
        val settings = TranslationSettings(provider = TranslationProvider.MICROSOFT.id)
        val translator = TextTranslator(client = client)
        assertTrue(translator.translate("test", overrideSettings = settings).isFailure)
        assertEquals("ok", translator.translate("test", overrideSettings = settings).getOrThrow())
        assertEquals("ok", translator.translate("another", overrideSettings = settings).getOrThrow())
        assertEquals(1, expiredUses.get())
        assertEquals(3, authCalls.get())
    }

    @Test
    fun perRequestSettingsSkipSharedCacheAndNeverReplaceSavedConfiguration() = runBlocking {
        val calls = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls.incrementAndGet()
            chain.request().reply("""[[["ok","source",null,null,1]]]""")
        }.build()
        val translator = TextTranslator(client = client)
        val snapshot = translator.settings.value
        repeat(2) { assertEquals("ok", translator.translate("test", overrideSettings = snapshot).getOrThrow()) }
        repeat(2) { assertEquals("ok", translator.translate("test").getOrThrow()) }
        assertEquals(3, calls.get())
        assertEquals(snapshot, translator.settings.value)
    }
}
