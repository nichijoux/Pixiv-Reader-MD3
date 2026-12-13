package com.pixiv.api.network

import java.net.Proxy
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class PixivNetworkTest {
    private fun intercepted(url: String): Request {
        val client = OkHttpClient.Builder().addInterceptor(ImageInterceptor("mirror.example"))
            .addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("".toResponseBody()).build()
            }.build()
        val request = Request.Builder().url(url).header("Range", "bytes=30-")
            .header("Cookie", "private").header("Authorization", "secret").build()
        return client.newCall(request).execute().use { it.request }
    }

    @Test
    fun mirrorIsExactAndPreservesEncodedPathAndRange() {
        val request = intercepted("https://i.pximg.net/img/a%20b?sig=a%2Fb")
        assertEquals("https://mirror.example/img/a%20b?sig=a%2Fb", request.url.toString())
        assertEquals("https://app-api.pixiv.net/", request.header("Referer"))
        assertEquals("bytes=30-", request.header("Range"))
        assertNull(request.header("Authorization"))
        assertNull(request.header("Cookie"))
        val comic = intercepted("https://public-img-comic.pximg.net/a")
        assertEquals("public-img-comic.pximg.net", comic.url.host)
        assertEquals("https://comic.pixiv.net/", comic.header("Referer"))
        assertNull(intercepted("https://i.pximg.net.example/a").header("Referer"))
    }

    @Test
    fun validatesImageHostAndProxyArguments() {
        assertEquals("mirror.example", PixivNetwork.checkHost("Mirror.Example"))
        assertTrue(runCatching { PixivNetwork(imageHost = "https://host/path") }.isFailure)
        val proxy = PixivNetwork.proxy(Proxy.Type.HTTP, "127.0.0.1", 7890)
        assertEquals(Proxy.Type.HTTP, proxy.type())
        assertTrue(runCatching { PixivNetwork.proxy(Proxy.Type.SOCKS, "127.0.0.1", 0) }.isFailure)
        assertTrue(runCatching { PixivNetwork.proxy(Proxy.Type.HTTP, "127.0.0.1", 70000) }.isFailure)
    }
}
