package com.pixiv.reader.core.network.fanbox

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FanboxHeaderInterceptorTest {
    @Test fun anonymousSiteCallsNeverBorrowHeadersOrFollowAnotherHost() {
        val seen = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor(FanboxHeaderInterceptor()).addInterceptor { chain ->
            seen += chain.request()
            Response.Builder().protocol(Protocol.HTTP_1_1).request(chain.request())
                .code(200).message("fixture").body("{}".toResponseBody()).build()
        }.build()
        fun read(url: String) = client.newCall(Request.Builder().url(url)
            .header("Cookie", "PHPSESSID=fixture").header("Authorization", "Bearer fixture")
            .build()).execute().use { it.code }
        assertEquals(200, read("https://api.fanbox.cc/creator.listRecommended"))
        for (host in listOf("comic.pixiv.net", "app-api.pixiv.net", "downloads.fanbox.cc", "api.fanbox.cc:444")) {
            assertTrue(runCatching { read("https://$host/") }.exceptionOrNull() is IOException)
        }
        val request = seen.single()
        assertNull(request.header("Authorization"))
        assertNull(request.header("Cookie"))
        assertEquals("https://www.fanbox.cc", request.header("Origin"))
        assertEquals("https://www.fanbox.cc/", request.header("Referer"))
    }
}
