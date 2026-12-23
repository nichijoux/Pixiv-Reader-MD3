package com.pixiv.reader.desktop.network

import com.pixiv.reader.shared.SearchImage
import com.pixiv.reader.shared.SourceSearchException
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class SourceSearchTest {
    private val image = SearchImage("private-image.jpg", byteArrayOf(1, 2, 3))

    @Test fun multipartUsesAnonymousNameAndDoesNotAttachAccountHeaders() = runBlocking {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("saucenao.com", request.url.host)
            assertEquals("POST", request.method)
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            assertNull(request.header("Referer"))
            val body = Buffer().apply { request.body!!.writeTo(this) }.readUtf8()
            assertFalse(body.contains(image.name))
            assertTrue(body.contains("image.jpg"))
            assertTrue(body.contains("fixture-key"))
            val result = """{"header":{"long_remaining":32},"results":[{"header":{"similarity":97.6,
                "index_name":"Index #5: Pixiv Images - example.jpg"},"data":{"pixiv_id":"123","member_id":44,
                "ext_urls":["file:///private/","https://www.pixiv.net/artworks/123"]}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(result.toResponseBody()).build()
        }.build()
        SourceSearch(http).use {
            val found = it.find(image, "fixture-key")
            assertEquals(32, found.remaining)
            assertEquals(123L, found.matches.single().pixivId)
            assertEquals(44L, found.matches.single().memberId)
            assertEquals("https://www.pixiv.net/artworks/123", found.matches.single().externalUrls.single())
        }
    }

    @Test fun thumbnailRequestsAreLimitedToTheProviderAndDoNotUseAccountHeaders() = runBlocking {
        var requests = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            val request = chain.request()
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            assertEquals("img1.saucenao.com", request.url.host)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(byteArrayOf(1, 2, 3).toResponseBody("image/jpeg".toMediaType())).build()
        }.build()
        SourceSearch(http).use { client ->
            assertTrue(runCatching { client.thumbnail("https://external.invalid/thumb") }.isFailure)
            assertTrue(runCatching { client.thumbnail("http://img1.saucenao.com/thumb") }.isFailure)
            assertArrayEquals(byteArrayOf(1, 2, 3), client.thumbnail("https://img1.saucenao.com/thumb"))
            assertEquals(1, requests)
        }
    }

    @Test fun httpFailureDoesNotExposeBody() = runBlocking {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(429)
                .message("Limit").body("secret-response".toResponseBody()).build()
        }.build()
        SourceSearch(http).use {
            val exception = runCatching { it.find(image, "") }.exceptionOrNull()
            assertEquals(429, (exception as SourceSearchException).status)
            assertFalse(exception.toString().contains("secret-response"))
        }
    }

    @Test fun cancelStopsTheUploadCall() = runBlocking {
        val started = CompletableDeferred<okhttp3.Call>()
        val end = java.util.concurrent.CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            started.complete(chain.call())
            end.await(4, java.util.concurrent.TimeUnit.SECONDS)
            throw java.io.IOException("cancelled")
        }.build()
        SourceSearch(http).use {
            try {
                val task = launch { it.find(image, "") }
                val call = withTimeout(4000) { started.await() }
                task.cancelAndJoin()
                assertTrue(call.isCanceled())
            } finally {
                end.countDown()
            }
        }
    }
}
