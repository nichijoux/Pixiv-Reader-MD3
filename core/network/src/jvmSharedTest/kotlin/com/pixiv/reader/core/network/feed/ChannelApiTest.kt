package com.pixiv.reader.core.network.feed

import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.config.NovelChannel
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class ChannelApiTest {
    private val requests = mutableListOf<HttpUrl>()
    private val replies = ArrayDeque<String>()
    private val api = Retrofit.Builder()
        .baseUrl("https://app-api.pixiv.net/")
        .addConverterFactory(GsonConverterFactory.create())
        .client(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.url
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(replies.removeFirst().toResponseBody("application/json".toMediaType())).build()
        }.build()).build().create(AppApi::class.java)

    @Test fun novelTabAndCombinedFollowKeepTheirVisibilityAndDifferentPageTypes() = runBlocking {
        replies += """{"novels":[{"id":11}]}"""
        replies += """{"novels":[{"id":12}]}"""
        replies += """{"novels":[{"id":13}]}"""
        replies += """{"series":[{"id":14}]}"""
        assertEquals(11L, api.novelPage(NovelChannel.RECOMMEND).items.single().id)
        assertEquals(12L, api.novelPage(NovelChannel.FOLLOW).items.single().id)
        assertEquals(13L, api.novelPage(NovelChannel.FOLLOW, includePrivate = true).items.single().id)
        assertEquals(14L, api.watchPage(true).items.single().id)
        assertEquals("/v1/novel/recommended", requests[0].encodedPath)
        assertEquals("public", requests[1].queryParameter("restrict"))
        assertEquals("all", requests[2].queryParameter("restrict"))
        assertEquals("/v1/watchlist/novel", requests[3].encodedPath)
        assertEquals(true, runCatching { api.novelPage(NovelChannel.WATCHLIST) }.isFailure)
        assertEquals(4, requests.size)
    }

    @Test fun artworkChannelsUseTheirOwnEndpointAndCursor() = runBlocking {
        val animated = "https://app-api.pixiv.net/v1/search/illust?offset=1&content_type=ugoira"
        val manga = "https://app-api.pixiv.net/v1/manga/recommended?offset=2"
        replies += """{"illusts":[{"id":1,"type":"ugoira","width":500,"height":700}],"next_url":"$animated"}"""
        replies += """{"illusts":[{"id":2}],"next_url":"$manga"}"""
        replies += """{"illusts":[{"id":3}]}"""
        replies += """{"illusts":[{"id":4}]}"""
        replies += """{"illusts":[{"id":5}]}"""
        val first = api.artworkPage(MangaContentType.UGOIRA)
        val second = api.artworkPage(MangaContentType.MANGA)
        assertEquals(500 to 700, first.items.single().let { it.width to it.height })
        assertEquals(3L, api.artworkPage(MangaContentType.ILLUST).items.single().id)
        assertEquals(4L, api.artworkPage(MangaContentType.UGOIRA, first.nextPageUrl).items.single().id)
        assertEquals(5L, api.artworkPage(MangaContentType.MANGA, second.nextPageUrl).items.single().id)
        assertEquals(listOf("動画", "date_desc", "ugoira"), listOf("word", "sort", "content_type").map {
            requests.first().queryParameter(it)
        })
        assertEquals("/v1/manga/recommended", requests[1].encodedPath)
        assertEquals("/v1/illust/recommended", requests[2].encodedPath)
        assertEquals(listOf(animated, manga), requests.takeLast(2).map { it.toString() })
    }

    @Test fun homeKeepsIndependentCursorsAndOnlyPublishesUniqueTagNames() = runBlocking {
        val cursor = "https://app-api.pixiv.net/v1/illust/recommended?offset=20&seed=x%2By"
        replies += """{"illusts":[{"id":1}],"next_url":"$cursor"}"""
        replies += """{"illusts":[{"id":2}]}"""
        replies += """{"illusts":[{"id":3}]}"""
        replies += """{"trend_tags":[null,{},{"tag":" sky ","translated_name":" 天空 ","illust":{"id":9}},
            {"tag":"sky"},{"tag":"sea","translated_name":" "}]}"""
        val page = api.homePage(HomeFeed.RECOMMEND)
        assertEquals(1L, page.items.single().id)
        assertEquals(2L, api.homePage(HomeFeed.FOLLOW).items.single().id)
        assertEquals(3L, api.homePage(HomeFeed.RECOMMEND, page.nextPageUrl).items.single().id)
        assertEquals(listOf(TrendingTag("sky", "天空"), TrendingTag("sea")), api.homeTags())
        assertEquals("/v1/illust/recommended", requests[0].encodedPath)
        assertEquals("true", requests[0].queryParameter("include_ranking_illusts"))
        assertEquals("/v2/illust/follow", requests[1].encodedPath)
        assertEquals("all", requests[1].queryParameter("restrict"))
        assertEquals(cursor, requests[2].toString())
        assertEquals("/v1/trending-tags/illust", requests[3].encodedPath)
    }
}
