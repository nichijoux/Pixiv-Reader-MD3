package com.pixiv.reader.core.network.session

import com.google.gson.Gson
import com.pixiv.api.network.ImageInterceptor
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class NetworkProbeTest {
    @Test fun legacySettingsFallBackToSystemAndPreserveTheMirror() {
        val gson = Gson()
        for (mode in listOf("system", "direct", "experimental")) {
            val json = """{"proxyMode":"$mode","experimentalDirect":true,"directResolver":2,"imageHost":"Mirror.Example"}"""
            val settings = gson.fromJson(json, NetworkSettings::class.java).normalized()
            assertEquals(NetworkForm("mirror.example"), settings.form())
            assertNull(settings.build().proxy)
            assertEquals(gson.toJson(NetworkSettings("mirror.example")), gson.toJson(settings))
        }
    }

    @Test fun manualProxyKeepsSystemDnsAndOverridesLegacyFlags() {
        val json = """{"experimentalDirect":true,"proxyMode":"socks","proxyHost":"localhost","proxyPort":"1080"}"""
        val settings = Gson().fromJson(json, NetworkSettings::class.java).normalized()
        val client = settings.build().configure(OkHttpClient.Builder()).build()
        assertEquals(java.net.Proxy.Type.SOCKS, client.proxy?.type())
        assertSame(okhttp3.Dns.SYSTEM, client.dns)
        assertTrue(settings.form().usesExplicitProxy)
    }

    @Test fun loginHtmlAndTruncatedImagesNeverPassContentProbe() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor(ImageInterceptor()).addInterceptor { chain ->
            val request = chain.request()
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            val bytes = when (request.url.host) {
                "oauth.secure.pixiv.net" -> {
                    assertEquals("HEAD", request.method)
                    byteArrayOf()
                }
                "i.pximg.net" -> {
                    assertEquals("GET", request.method)
                    assertEquals("https://app-api.pixiv.net/", request.header("Referer"))
                    byteArrayOf(-1, -40, -1, 0)
                }
                else -> {
                    assertEquals("GET", request.method)
                    assertEquals("app-api.pixiv.net", request.url.host)
                    "<html>sign in</html>".toByteArray()
                }
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_2).code(200)
                .message("OK").body(bytes.toResponseBody()).build()
        }.build()
        val result = probeTargets(client) { true }
        assertEquals(listOf(false, null, false), result.map { it.contentValid })
        assertEquals(listOf(false, true, false), result.map { it.passed })
    }

    @Test fun sameConnectionAfterNormalizingTheForm() {
        val form = NetworkForm(" ONE.EXAMPLE ", "http", " Proxy.Example ", " 08080 ")
        val canonical = NetworkForm("one.example", "http", "proxy.example", "8080")
        assertFalse(form.changedFrom(canonical))
        assertEquals(canonical, NetworkSettings(form).normalized().form())
        assertEquals(NetworkSettings(canonical).build(), NetworkSettings(form).build())
        assertTrue(form.copy(proxyMode = "socks").changedFrom(form))
        assertFalse(NetworkForm(proxyHost = "inactive", proxyPort = "123").changedFrom(NetworkForm()))
        for (bad in listOf(form.copy(proxyPort = "0"), form.copy(proxyHost = ""), form.copy(proxyMode = "other"),
            form.copy(imageHost = "https://proxy.invalid"), form.copy(proxyPort = "65536"))) {
            assertTrue(bad.changedFrom(form))
            assertThrows(InvalidNetworkForm::class.java) { NetworkSettings(bad).build() }
        }
    }

    @Test fun offlineTargetsKeepOrderRejectionAndNetworkFailureSeparate() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("HEAD", request.method)
            assertNull(request.header("Cookie"))
            assertNull(request.header("Authorization"))
            val code = when (request.url.host) {
                "app-api.pixiv.net" -> 200
                "oauth.secure.pixiv.net" -> 403
                "i.pximg.net" -> throw UnknownHostException("fixture")
                else -> error("unexpected fixture")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("fixture").body("".toResponseBody()).build()
        }.build()
        val result = probeTargets(client)
        assertEquals(NetworkProbeTarget.entries, result.map { it.target })
        assertTrue(result[0].isReachable)
        assertTrue(result[1].isRejectedByServer)
        assertEquals(NetworkProbeError.DNS_FAILED, result[2].error)
        assertFalse(result[2].isReachable)
    }

    @Test fun cancellingProbeStopsAllThreePendingCalls() = runBlocking {
        val started = CountDownLatch(3)
        val cancelled = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            started.countDown()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
            while (!chain.call().isCanceled() && System.nanoTime() < deadline) Thread.sleep(5)
            if (chain.call().isCanceled()) cancelled.incrementAndGet()
            throw IOException("stopped")
        }.build()
        val request = async(Dispatchers.Default) { probeTargets(client) }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        withTimeout(3_000) { request.cancelAndJoin() }
        assertEquals(3, cancelled.get())
    }
}
