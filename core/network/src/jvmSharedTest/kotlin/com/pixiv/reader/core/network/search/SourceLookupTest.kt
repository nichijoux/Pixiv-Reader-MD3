package com.pixiv.reader.core.network.search

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SourceLookupTest {
    @Test fun invalidInputsDoNotSendAndErrorsNeverExposeTheBody() = runBlocking {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val request = chain.request()
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("sample")
                .code(if (calls == 1) 401 else 200)
                .body("""{"header":{"status":-2,"message":"private-body"}}""".toResponseBody()).build()
        }.build()
        suspend fun failure(image: ByteArray, key: String): Int {
            val error = runCatching { client.searchSources(image, key, "fixture") }.exceptionOrNull()
            assertFalse(error.toString().contains("private-body"))
            return (error as SourceSearchException).status
        }
        assertEquals(-100, failure(byteArrayOf(), ""))
        assertEquals(403, failure(byteArrayOf(1), "invalid\ninput"))
        assertEquals(0, calls)
        assertEquals(401, failure(byteArrayOf(1), ""))
        assertEquals(-2, failure(byteArrayOf(1), ""))
        assertEquals(2, calls)
    }

    @Test fun onlyDisplayableResultsAndSafeThumbnailAddressesSurvive() = runBlocking {
        val body = """{"header":{"long_remaining":9},"results":[
            {"header":{"similarity":123,"thumbnail":"https://example.invalid/thumb"},
             "data":{"ext_urls":["file:///private/","https://www.pixiv.net/artworks/11"]}},
            {"header":{"similarity":"NaN"},"data":{}}]}"""
        val client = OkHttpClient.Builder().addInterceptor {
            Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val result = client.searchSources(byteArrayOf(1), "", "fixture")
        assertEquals(9, result.remaining)
        val row = result.matches.single()
        assertEquals(100.0, row.similarity, 0.0)
        assertEquals(11L, row.pixivId)
        assertEquals(listOf("https://www.pixiv.net/artworks/11"), row.externalUrls)
        assertNull(row.thumbnailUrl)
    }
}
