package com.pixiv.reader.core.network.session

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
            assertThrows(IllegalArgumentException::class.java) { NetworkSettings(bad).build() }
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
