package com.pixiv.reader.core.network.fanbox

import com.pixiv.api.network.FanboxApi
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class FanboxRequestsTest {
    private val calls = mutableListOf<HttpUrl>()
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val api = Retrofit.Builder().baseUrl("https://api.fanbox.cc/")
        .addConverterFactory(GsonConverterFactory.create())
        .client(OkHttpClient.Builder().addInterceptor { chain ->
            calls += chain.request().url
            val (status, body) = replies.removeFirst()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()).build().create(FanboxApi::class.java)

    @Test fun absentCookieSkipsPrivateRequestsAnd401IsDistinctFromNetworkError() = runBlocking {
        for (value in listOf(null, "PHPSESSID=sample", "X_FANBOXSESSID=bad", "FANBOXSESSID=  ; other=a")) {
            assertNull(fanboxSession(value))
        }
        assertEquals("fixture", fanboxSession("locale=ja; FANBOXSESSID=fixture; flag=1"))
        assertNull(api.homePosts(false, null))
        assertTrue(calls.isEmpty())
        replies += 401 to "{}"
        assertNull(api.homePosts(true, null))
        replies += 503 to "{}"
        assertTrue(runCatching { api.homePosts(true, null) }.exceptionOrNull() is HttpException)
        replies += 200 to """{"body":{"creators":[{"creatorId":"sea"},null,{"creatorId":"sea"}]}}"""
        assertEquals("sea", api.recommendedCreators().single().creatorId)
    }

    @Test fun onlyTheOriginalHomeCursorCanCarryASiteSession() = runBlocking {
        val cursor = "https://api.fanbox.cc/post.listHome?maxId=13&limit=10"
        replies += 200 to """{"body":{"items":[{"id":"13","isRestricted":true,"excerpt":"隐藏"},null,{}],"nextUrl":"$cursor"}}"""
        val first = requireNotNull(api.homePosts(true, null))
        assertEquals(cursor, first.cursor)
        assertEquals("13", first.items.single().id)
        assertNull(first.items.single().excerpt)
        for (bad in listOf(
            cursor.replace("api.fanbox.cc", "app-api.pixiv.net"), cursor.replace("https:", "http:"),
            cursor.replace("api.", "fixture@api."), cursor.replace("listHome", "get"), cursor + "#ignored",
        )) {
            assertTrue(runCatching { api.homePosts(true, bad) }.isFailure)
        }
        assertEquals(1, calls.size)
        replies += 401 to "{}"
        assertNull(api.homePosts(true, first.cursor))
        assertEquals(cursor, calls.last().toString())
    }
}
