package com.pixiv.reader.core.network.comic

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComicHeaderInterceptorTest {
    @Test fun onlyTheSecureSiteGetsSiteHeadersAndCdnKeepsItsOwnReferer() {
        val client = OkHttpClient.Builder().addInterceptor(ComicHeaderInterceptor()).addInterceptor { chain ->
            Response.Builder().protocol(Protocol.HTTP_1_1).request(chain.request())
                .code(200).message("fixture").body("{}".toResponseBody()).build()
        }.build()
        fun read(url: String) = client.newCall(Request.Builder().url(url)
            .header("Cookie", "FANBOXSESSID=fixture").header("Authorization", "Bearer fixture")
            .header("Referer", "https://comic.pixiv.net/viewer/stories/1").build()).execute().use { it.request }
        val site = read("https://comic.pixiv.net/api/app/top/v8")
        assertNull(site.header("Authorization"))
        assertNull(site.header("Cookie"))
        assertEquals("pixivcomic", site.header("X-Requested-With"))
        assertEquals("https://comic.pixiv.net/", site.header("Referer"))
        for (url in listOf(
            "https://public-img-comic.pximg.net/image", "https://api.fanbox.cc/", "https://comic.pixiv.net:444/",
            "https://user@comic.pixiv.net/", "http://comic.pixiv.net/",
        )) {
            val other = read(url)
            assertNull(other.header("Authorization"))
            assertNull(other.header("Cookie"))
            assertNull(other.header("Origin"))
            assertNull(other.header("X-Requested-With"))
            assertEquals("https://comic.pixiv.net/viewer/stories/1", other.header("Referer"))
        }
    }
}
