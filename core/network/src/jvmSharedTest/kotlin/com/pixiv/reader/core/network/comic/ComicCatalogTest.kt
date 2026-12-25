package com.pixiv.reader.core.network.comic

import com.pixiv.api.network.ComicApi
import com.pixiv.reader.feature.comic.state.canRead
import com.pixiv.reader.feature.comic.state.comicResultPage
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class ComicCatalogTest {
    private val calls = mutableListOf<HttpUrl>()
    private val replies = ArrayDeque<String>()
    private val catalog = ComicCatalog(Retrofit.Builder().baseUrl("https://comic.pixiv.net/")
        .addConverterFactory(GsonConverterFactory.create())
        .client(OkHttpClient.Builder().addInterceptor { chain ->
            calls += chain.request().url
            val body = """{"data":${replies.removeFirst()}}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()).build().create(ComicApi::class.java))

    @Test fun frontLabelsAndBothRankingsPreserveOrderAndIgnoreBrokenCards() = runBlocking {
        val items = """[null,{"id":8,"title":"海","stories_count":5,"main_image_url":"cover"},{"id":0},{"id":8},{"id":3}]"""
        replies += """{"banners":[null,{"id":9,"url":"/works/8"}],"recent_updated_official_works":$items}"""
        val front = catalog.front()
        assertEquals("/works/8", front.banners.single().url)
        assertEquals(listOf(8L, 3L), front.recentWorks.map { it.id })
        assertEquals("cover", front.recentWorks.first().cover)
        assertEquals(5, front.recentWorks.first().storiesCount)
        replies += """{"labels":["総合",null,"","日常","総合"]}"""
        assertEquals(listOf("総合", "日常"), catalog.labels())
        for (weekly in listOf(true, false)) {
            replies += """{"ranking":$items}"""
            assertEquals(front.recentWorks, catalog.rankings("日常", weekly))
            assertEquals("日常", calls.last().queryParameter("label"))
        }
        assertEquals(listOf("top/v8", "rankings/weekly/labels", "rankings/weekly/v3", "rankings/popularity"),
            calls.map { it.encodedPath.removePrefix("/api/app/") })
    }

    @Test fun exactPageOfRepeatedCardsStillRequestsSecondPageAndStopsAtEmpty() = runBlocking {
        val rows = List(30) { """{"id":1,"name":"海","image":{"thumbnail":"small"}}""" }
        replies += """{"official_works":[${rows.joinToString()}]}"""
        val first = comicResultPage(" 海/空 ", null, catalog::find)
        assertEquals(30, first.items.size)
        assertEquals("small", first.items.first().cover)
        assertEquals("page:2", first.next)
        replies += """{"official_works":[]}"""
        assertNull(comicResultPage("海/空", first.next, catalog::find).next)
        assertEquals(listOf("1", "2"), calls.map { it.queryParameter("page") })
        assertTrue(calls.all { it.pathSegments.last() == "海/空" })
    }

    @Test fun nullWorkInGsonResponseDoesNotShortenTheRawPage() = runBlocking {
        val rows = List(29) { """{"id":${it + 1}}""" }
        replies += """{"official_works":[null,${rows.joinToString()}]}"""
        val page = comicResultPage("海", null, catalog::find)
        assertEquals((1L..29L).toList(), page.items.map { it.id })
        assertEquals("page:2", page.next)
    }

    @Test fun workChecksIdentityAndOnlyPublicFreeChaptersAreReadable() = runBlocking {
        val free = """{"id":1,"state":"readable","sales_type":"free","viewer_path":"/viewer/stories/1"}"""
        replies += """{"official_work":{"id":2,"first_episode":$free,"tags":[null,{"name":"夏"}]}}"""
        val work = catalog.work(2)
        assertEquals("夏", work.tags.single().name)
        assertTrue(requireNotNull(work.firstEpisode).isReadable)
        assertEquals("/api/app/works/v5/2", calls.last().encodedPath)
        replies += """{"episodes":[null,{},{"state":"readable","episode":$free},
            {"state":"not_publishing","episode":$free},
            {"state":"readable","episode":{"id":2,"state":"readable","sales_type":"paid","is_purchased":true}},
            {"state":"readable","episode":{"id":3,"state":"readable","sales_type":"preview"}},
            {"state":"readable","episode":{"id":4,"state":"not_publishing","sales_type":"free"}},
            {"state":"readable","episode":{"id":5,"state":"readable"}}]}"""
        val rows = catalog.chapters(2, true)
        assertEquals(listOf(true, false, false, false, false, false), rows.map { it.canRead(work.firstEpisode) })
        assertEquals("/api/app/works/2/episodes/v2", calls.last().encodedPath)
        assertEquals("asc", calls.last().queryParameter("order"))
        replies += """{"official_work":{"id":3}}"""
        assertFalse(runCatching { catalog.work(2) }.isSuccess)
        replies += "null"
        assertTrue(runCatching { catalog.work(2) }.isFailure)
        assertTrue(runCatching { catalog.work(0) }.isFailure)
        assertEquals(4, calls.size)
    }
}
