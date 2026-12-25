package com.pixiv.reader.core.network.search

import com.pixiv.api.network.AppApi
import com.pixiv.reader.feature.discover.state.AiFilter
import com.pixiv.reader.feature.discover.state.R18Filter
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchMode
import com.pixiv.reader.feature.discover.state.SearchRequest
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
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class SearchApiTest {
    private val requests = mutableListOf<HttpUrl>()
    private val responses = ArrayDeque<String>()
    private val api = Retrofit.Builder()
        .baseUrl("https://app-api.pixiv.net/")
        .addConverterFactory(GsonConverterFactory.create())
        .client(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.url
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(responses.removeFirst().toResponseBody("application/json".toMediaType())).build()
        }.build())
        .build().create(AppApi::class.java)

    private val request = SearchRequest(
        requestWord = "夜空 100users入り", mode = SearchMode.PAGED, effectiveSort = "date_desc",
        searchTarget = "exact_match_for_tags", searchAiType = 0,
        startDate = "2026-01-01", endDate = "2026-01-31",
        effectiveFilters = SearchFilters(
            bookmarkNumMin = 5, lang = "ja", aiType = AiFilter.AI_ONLY, r18Mode = R18Filter.SAFE_ONLY,
        ),
    )
    private val params = mapOf(
        "word" to "夜空 100users入り", "sort" to "date_desc", "search_target" to "exact_match_for_tags",
        "start_date" to "2026-01-01", "end_date" to "2026-01-31", "bookmark_num_min" to "5",
        "lang" to "ja", "search_ai_type" to "0",
    )

    private fun assertPages(type: String, extra: Map<String, String>, cursor: String) {
        assertEquals(2, requests.size)
        val first = requests.first()
        assertEquals("/v1/search/$type", first.encodedPath)
        assertEquals(params + extra, first.queryParameterNames.associateWith { first.queryParameter(it) })
        assertEquals(params.size + extra.size, first.querySize)
        assertEquals(cursor, requests.last().toString())
    }

    @Test fun creatorsUseOnlyTheSubmittedWordAndTheirOwnCursor() = runBlocking {
        val cursor = "https://app-api.pixiv.net/v1/search/user?word=%E5%A4%9C&offset=30"
        responses += """{"user_previews":[{},null,{"user":{"id":2},"is_muted":true},{"user":{"id":3}}],"next_url":"$cursor"}"""
        responses += """{"user_previews":[{"user":{"id":4}}]}"""
        responses += """{"tags":[{},null,{"name":" sky "},{"name":"sky"},{"name":"stars"}]}"""
        val first = api.fetchUserPage(" 夜 ")
        assertEquals(3L, first.items.single().user?.id)
        assertTrue(runCatching { api.fetchUserPage("星", first.nextPageUrl) }.isFailure)
        assertTrue(runCatching { api.fetchUserPage("夜", cursor.replace("search/user", "user/following")) }.isFailure)
        assertEquals(4L, api.fetchUserPage("夜", first.nextPageUrl).items.single().user?.id)
        assertEquals(setOf("word"), requests.first().queryParameterNames)
        assertEquals("夜", requests.first().queryParameter("word"))
        assertEquals(cursor, requests[1].toString())
        assertEquals(listOf("sky", "stars"), api.suggestTagNames("s"))
        assertEquals("/v2/search/autocomplete", requests.last().encodedPath)
    }

    @Test fun illustParametersAndClientFiltersApplyAcrossPages() = runBlocking {
        val plan = request.copy(effectiveFilters = request.effectiveFilters.copy(
            tool = "pen", ratioPattern = "vertical", contentType = "manga", resolutionBucket = "Between1000And2999",
        ))
        val cursor = "https://app-api.pixiv.net/v1/search/illust?offset=30&word=%E5%A4%9C%2B"
        responses += """{"illusts":[{"id":1,"illust_ai_type":1},{"id":2,"illust_ai_type":2}],"next_url":"$cursor"}"""
        responses += """{"illusts":[{"id":3,"illust_ai_type":2,"x_restrict":2},{"id":4,"illust_ai_type":2},{"id":5}]}"""
        val first = api.fetchIllustPage(plan)
        val second = api.fetchIllustPage(plan, first.next_url)
        assertEquals(listOf(2L), first.items.map { it.id })
        assertEquals(listOf(4L), second.items.map { it.id })
        assertNull(second.next_url)
        assertPages("illust", mapOf(
            "tool" to "pen", "ratio_pattern" to "vertical", "content_type" to "manga",
            "width_min" to "1000", "height_min" to "1000", "width_max" to "2999", "height_max" to "2999",
        ), cursor)
    }

    @Test fun novelParametersAndClientFiltersApplyAcrossPages() = runBlocking {
        val plan = request.copy(effectiveFilters = request.effectiveFilters.copy(
            genre = 4, isOriginalOnly = true, isReplaceableOnly = true, bodyLengthUnit = 1,
            bodyLengthMin = 1500, bodyLengthMax = 2500,
        ))
        val cursor = "https://app-api.pixiv.net/v1/search/novel?offset=30&sort=date_desc"
        responses += """{"novels":[{"id":1,"novel_ai_type":2},{"id":2,"novel_ai_type":1}],"next_url":"$cursor"}"""
        responses += """{"novels":[{"id":3,"novel_ai_type":2,"x_restrict":1},{"id":4,"novel_ai_type":2},
            {"id":5,"novel_ai_type":2,"is_x_restricted":true},{"id":6}]}"""
        val first = api.fetchNovelPage(plan)
        val second = api.fetchNovelPage(plan, first.next_url)
        assertEquals(listOf(1L), first.items.map { it.id })
        assertEquals(listOf(4L), second.items.map { it.id })
        assertNull(second.next_url)
        assertPages("novel", mapOf(
            "genre" to "4", "is_original_only" to "true", "is_replaceable_only" to "true",
            "word_count_min" to "1500", "word_count_max" to "2500",
        ), cursor)
    }

    @Test fun restrictedNovelIncludesBothVendorFlags() = runBlocking {
        val plan = request.copy(effectiveFilters = SearchFilters(r18Mode = R18Filter.R18_ONLY))
        responses += """{"novels":[{"id":1},{"id":2,"x_restrict":2},{"id":3,"x_restrict":0,"is_x_restricted":true}]}"""
        assertEquals(listOf(2L, 3L), api.fetchNovelPage(plan).items.map { it.id })
    }

    @Test fun popularPreviewsDeduplicateWithinFirstTenAndStop() = runBlocking {
        val preview = request.copy(mode = SearchMode.POPULAR_PREVIEW, effectiveFilters = SearchFilters())
        val rows = (listOf(1, 1) + (2..10)).joinToString { """{"id":$it}""" }
        responses += """{"illusts":[$rows],"next_url":"ignored"}"""
        responses += """{"novels":[$rows],"next_url":"ignored"}"""
        val art = api.fetchIllustPage(preview)
        val books = api.fetchNovelPage(preview)
        assertEquals((1L..9L).toList(), art.items.map { it.id })
        assertEquals((1L..9L).toList(), books.items.map { it.id })
        assertNull(art.next_url)
        assertNull(books.next_url)
        assertEquals(listOf("/v1/search/popular-preview/illust", "/v1/search/popular-preview/novel"),
            requests.map { it.encodedPath })
    }
}
