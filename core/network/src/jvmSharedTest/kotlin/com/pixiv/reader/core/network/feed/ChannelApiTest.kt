package com.pixiv.reader.core.network.feed

import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    @Test fun notificationGroupsKeepIdentityAcrossEmptyPagesFailureAndRetry() = runBlocking {
        val root = "https://app-api.pixiv.net/v1/notification/list?offset=1"
        val more = "https://app-api.pixiv.net/v1/notification/view-more?notification_id=7&offset=3"
        replies += """{"notifications":[{"id":7,"view_more":{"title":"关注","unread_exists":false}},
            {"id":0},null],"next_url":"$root"}"""
        val inbox = api.notificationPage(true, null)
        assertEquals("/v1/notification/list", requests.single().encodedPath)
        val group = inbox.items.single()
        assertEquals(false, group.groupUnread)
        assertEquals("关注", group.groupTitle)
        assertEquals(root, inbox.nextPageUrl)
        replies += """{"notifications":[],"next_url":"$more"}"""
        val page = api.notificationPage(true, group.id)
        assertEquals("7", requests.last().queryParameter("notification_id"))
        assertEquals("/v1/notification/view-more", requests.last().encodedPath)
        assertTrue(page.items.isEmpty())
        assertEquals(more, page.nextPageUrl)
        for (id in listOf(null, 8L, -1L, 0L)) {
            assertTrue(runCatching { api.notificationPage(true, id, more) }.isFailure)
        }
        assertTrue(runCatching { api.notificationPage(true, group.id, root) }.isFailure)
        assertTrue(runCatching { api.notificationPage(false, null) }.isFailure)
        assertTrue(runCatching { api.notificationPage(false, 7, more) }.isFailure)
        assertEquals(2, requests.size)
        replies += "{"
        assertTrue(runCatching { api.notificationPage(true, group.id, more) }.isFailure)
        replies += """{"notifications":[{"id":13,"target_url":"pixiv://users/12"}]}"""
        assertEquals("pixiv://users/12", api.notificationPage(true, group.id, more).items.single().target)
        assertEquals(listOf(more, more), requests.takeLast(2).map(HttpUrl::toString))
        replies += """{"notifications":null}"""
        assertTrue(api.notificationPage(true, null, root).items.isEmpty())
    }

    @Test fun seriesPagesPreserveApiOrderAndNeverCrossKindsOrSeries() = runBlocking {
        val novelCursor = "https://app-api.pixiv.net/v2/novel/series?series_id=7&last_order=2"
        val comicCursor = "https://app-api.pixiv.net/v1/illust/series?illust_series_id=7&last_order=2"
        replies += """{"novel_series_detail":{"id":7,"content_count":3},
            "novels":[{"id":9},{"id":2},{"id":9}],"next_url":"$novelCursor"}"""
        replies += """{"illust_series_detail":{"id":7,"series_work_count":3},
            "illusts":[{"id":2},{"id":9},{"id":2}],"next_url":"$comicCursor"}"""
        val books = api.novelSeriesPage(7)
        val comics = api.mangaSeriesPage(7)
        assertEquals(listOf(9L, 2L), books.items.map { it.id })
        assertEquals(listOf(2L, 9L), comics.items.map { it.id })
        assertTrue(runCatching { api.novelSeriesPage(7, comics.next_url) }.isFailure)
        assertTrue(runCatching { api.mangaSeriesPage(7, books.next_url) }.isFailure)
        assertTrue(runCatching { api.mangaSeriesPage(8, comics.next_url) }.isFailure)
        assertTrue(runCatching { api.watchPage(true, "https://app-api.pixiv.net/v1/watchlist/manga") }.isFailure)
        assertEquals(2, requests.size)
        replies += """{"novels":[{"id":3,"series":{"id":8}}]}"""
        replies += """{"illust_series_detail":{"id":8}}"""
        assertTrue(runCatching { api.novelSeriesPage(7, books.next_url) }.isFailure)
        assertTrue(runCatching { api.mangaSeriesPage(7, comics.next_url) }.isFailure)
        assertEquals(novelCursor, requests[2].toString())
        assertEquals(comicCursor, requests[3].toString())
    }

    @Test fun detailAndRelatedResultsBelongToTheRequestedKindAndWork() = runBlocking {
        replies += """{"illust":{"id":1,"title":"image"}}"""
        replies += """{"novel":{"id":1,"title":"book"}}"""
        replies += """{"illust":{"id":2,"title":"wrong"}}"""
        replies += """{"novel":{"id":1,"visible":false,"title":"unavailable"}}"""
        assertEquals("image", api.artworkDetail(1)?.title)
        assertEquals("book", api.novelDetail(1)?.title)
        assertEquals(null, api.artworkDetail(1))
        assertEquals(null, api.novelDetail(1))
        val cursor = "https://app-api.pixiv.net/v2/illust/related?illust_id=1&offset=20"
        replies += """{"illusts":[{"id":1},null,{"id":2,"visible":false},{"id":3},{"id":4,"is_muted":true}],
            "next_url":"$cursor"}"""
        replies += """{"illusts":[{"id":5}]}"""
        val first = api.relatedArtwork(1)
        assertEquals(listOf(3L), first.items.map { it.id })
        assertTrue(runCatching { api.relatedArtwork(3, first.nextPageUrl) }.isFailure)
        assertEquals(listOf(5L), api.relatedArtwork(1, first.nextPageUrl).items.map { it.id })
        assertEquals(cursor, requests.last().toString())
        assertEquals(6, requests.size)
    }

    @Test fun catalogBindsPrivateCursorAndNativePayloadToTheirOriginalAccount() = runBlocking {
        var owner = 8L
        val cursor = "https://app-api.pixiv.net/v1/user/bookmarks/illust?user_id=8&restrict=private&offset=20"
        val query = Query(Feed.BOOKMARKS, id = 8, privateOnly = true)
        val request = { AppRequests(api, uid = owner) }
        val rows = PixivCatalog(request, showMasked = true, entry = ::UserEntry)
        val works = PixivCatalog<Work>(request, showMasked = false) { work, _, _ -> work }
        val result = """{"illusts":[{"id":32,"user":{"id":4}}],"next_url":"$cursor"}"""
        replies += result
        replies += result
        val first = rows.fetch(query)
        assertEquals(32L, first.items.single().image?.id)
        assertEquals(first.items.single().work, works.fetch(query).items.single())
        assertEquals(cursor, first.cursor)
        owner = 11L
        assertTrue(runCatching { rows.fetch(query, first.cursor) }.isFailure)
        assertTrue(runCatching { works.fetch(query, first.cursor) }.isFailure)
        assertEquals(listOf("private", "private"), requests.map { it.queryParameter("restrict") })
    }

    @Test fun personalListsBindVisibilityToTheViewerTargetAndKind() = runBlocking {
        val own = UserListRequest(UserList.BOOKMARKS, 8, 8, true, "星 空")
        val other = UserListRequest(UserList.BOOKMARKS, 7, 8, true)
        val followers = UserListRequest(UserList.FOLLOWING, 7, 8, true)
        val readers = UserListRequest(UserList.BOOKMARK_USERS, 8, 8, true)
        assertTrue(own.canSelectVisibility)
        assertFalse(other.canSelectVisibility)
        assertFalse(followers.canSelectVisibility)
        assertFalse(readers.canSelectVisibility)
        replies += """{"illusts":[{"id":3,"user":{"id":90}}]}"""
        replies += """{"illusts":[]}"""
        replies += """{"user_previews":[{"user":{"id":90}},null,{"is_muted":true,"user":{"id":91}}]}"""
        replies += """{"user_previews":[]}"""
        replies += """{"novels":[]}"""
        assertEquals(3L, api.userArtwork(own).items.single().id)
        assertTrue(api.userArtwork(other).items.isEmpty())
        assertEquals(90L, api.userPeople(followers).items.single().user?.id)
        assertTrue(api.userPeople(readers).items.isEmpty())
        api.userBooks(UserListRequest(UserList.BOOKMARK_NOVELS, 8, 8, true))
        assertEquals(listOf("private", "public", "public", null, "private"), requests.map { it.queryParameter("restrict") })
        assertEquals("星 空", requests[0].queryParameter("tag"))
        assertEquals("7", requests[1].queryParameter("user_id"))
        assertEquals("7", requests[2].queryParameter("user_id"))
        assertEquals("8", requests[3].queryParameter("illust_id"))
        assertTrue(runCatching { api.userArtwork(readers) }.isFailure)
        assertTrue(runCatching { api.userPeople(UserListRequest(UserList.FOLLOWING, 0, 8)) }.isFailure)
        assertEquals(5, requests.size)
    }

    @Test fun switchedAccountAndOtherKindsCannotUseThePreviousCursor() = runBlocking {
        val own = UserListRequest(UserList.FOLLOWING, 8, 8, true)
        val cursor = "https://app-api.pixiv.net/v1/user/following?user_id=8&restrict=private&offset=20"
        replies += """{"user_previews":[],"next_url":"$cursor"}"""
        replies += """{"user_previews":[{"user":{"id":23}}]}"""
        val next = api.userPeople(own).nextPageUrl
        assertEquals(23L, api.userPeople(own, next).items.single().user?.id)
        assertEquals(cursor, requests.last().toString())
        for (request in listOf(UserListRequest(UserList.FOLLOWING, 8, 9, true),
            UserListRequest(UserList.FOLLOWING, 8, 8), UserListRequest(UserList.FOLLOWING, 7, 7, true),
            UserListRequest(UserList.RELATED, 8, 8), UserListRequest(UserList.BOOKMARK_USERS, 8, 8))) {
            assertTrue(runCatching { api.userPeople(request, next) }.isFailure)
        }
        assertTrue(runCatching { api.userPeople(own, "$cursor&user_id=7") }.isFailure)
        assertTrue(runCatching { api.userPeople(own, cursor.replace("pixiv.net", "example.invalid")) }.isFailure)
        assertEquals(2, requests.size)
    }

    @Test fun restrictedOrMismatchedProfilesHaveNeitherHeaderNorWorksFromAnotherUser() = runBlocking {
        replies += """{"user":{"id":1,"name":"first"},"profile":{"total_novels":2}}"""
        replies += """{"user":{"id":2,"name":"hidden","is_access_blocking_user":true},"profile":{"total_manga":9}}"""
        replies += """{"user":{"id":1,"name":"wrong"},"profile":{"total_manga":6}}"""
        replies += """{"user":{"id":2},"profile":{"total_illusts":0,"total_manga":0,"total_novels":0}}"""
        assertEquals("first", api.userProfile(1).user?.name)
        repeat(2) {
            val restricted = api.userProfile(2)
            assertEquals(null, restricted.user)
            assertEquals(null, restricted.profile)
        }
        val empty = api.userProfile(2)
        assertEquals(2L, empty.user?.id)
        assertEquals(0, empty.profile?.total_novels)
        val request = UserListRequest(UserList.MANGA, 2, 7)
        replies += """{"illusts":[{"id":10,"user":{"id":1}},{"id":11,"user":{"id":2}}]}"""
        assertEquals(listOf(11L), api.userArtwork(request).items.map { it.id })
        assertEquals("manga", requests.last().queryParameter("type"))
        replies += """{"novel_series_details":[{"id":10,"title":"book"}]}"""
        replies += """{"illust_series_details":[{"id":10,"title":"art"}]}"""
        assertEquals("book", api.userNovelSeries(UserListRequest(UserList.NOVEL_SERIES, 2, 7)).items.single().title)
        assertEquals("art", api.userMangaSeries(UserListRequest(UserList.MANGA_SERIES, 2, 7)).items.single().title)
    }

    @Test fun articlePageKeepsTheCursorAndShowsInvalidLinksWithoutLaunchingThem() = runBlocking {
        val cursor = "https://app-api.pixiv.net/v1/spotlight/articles?category=all&offset=4"
        replies += """{"spotlight_articles":[null,{"id":0},
            {"id":1,"pure_title":" ","title":"<b>Sea &amp; sky</b>","category":"art","article_url":"file:///x"},
            {"id":2,"pure_title":" Star ","article_url":"https://www.pixivision.net/a/2"},
            {"id":3,"article_url":"https://name@example.invalid/"},
            {"id":4,"article_url":"https://example.invalid:81/p"}],"next_url":"$cursor"}"""
        replies += """{"spotlight_articles":null}"""
        val first = api.articlePage()
        assertEquals(listOf(1L, 2L, 3L, 4L), first.items.map { it.id })
        assertEquals("art", first.items.first().category)
        assertEquals(listOf("Sea & sky", "Star"), first.items.take(2).map { it.title })
        assertEquals(listOf("https://www.pixivision.net/a/2"), first.items.mapNotNull { it.link })
        assertEquals(cursor, first.nextPageUrl)
        assertTrue(api.articlePage(first.nextPageUrl).items.isEmpty())
        assertEquals("all", requests.first().queryParameter("category"))
        assertEquals(cursor, requests.last().toString())
    }

    @Test fun incompatibleChannelScopeModeOrHostCannotConsumeACursor() = runBlocking {
        val base = "https://app-api.pixiv.net"
        val animated = "$base/v1/search/illust?content_type=ugoira&word=%E5%8B%95%E7%94%BB&sort=date_desc&offset=2"
        val publicPage = "$base/v1/novel/follow?restrict=public&offset=4"
        val all = publicPage.replace("public", "all")
        val day = RankingBoard.ILLUST.request("day", "2024-02-29")
        val exact = "$base/v1/illust/ranking?mode=day&date=2024-02-29&offset=30&token=x%2By"
        val foreign = listOf<suspend () -> Unit>(
            { api.homePage(HomeFeed.RECOMMEND, "$base/v2/illust/follow") },
            { api.homePage(HomeFeed.FOLLOW, "$base/v2/illust/follow?restrict=private") },
            { api.artworkPage(MangaContentType.MANGA, animated) },
            { api.artworkPage(MangaContentType.UGOIRA, animated.replace("ugoira", "manga")) },
            { api.artworkPage(MangaContentType.UGOIRA, "$animated&word=other") },
            { api.novelPage(NovelChannel.FOLLOW, all) },
            { api.novelPage(NovelChannel.FOLLOW, publicPage, includePrivate = true) },
            { api.novelPage(NovelChannel.RECOMMEND, publicPage) },
            { api.artworkRanking(day, exact.replace("mode=day", "mode=week")) },
            { api.artworkRanking(day, exact.replace("02-29", "02-28")) },
            { api.artworkRanking(day, "$exact&mode=day_ai") },
            { api.novelRanking(RankingBoard.NOVEL.request(), exact) },
            { api.creatorRanking(RankingBoard.USERS.request(), exact) },
            { api.articlePage("https://example.invalid/v1/spotlight/articles") },
            { api.articlePage("$base/v1/spotlight/articles?category=other") },
        )
        replies += """{"illusts":[]}"""
        for ((index, call) in foreign.withIndex()) {
            assertTrue("游标样例 $index", runCatching { call() }.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(requests.isEmpty())
        replies += """{"novels":[]}"""
        replies += """{"novels":[]}"""
        replies += """{"illusts":[]}"""
        api.artworkPage(MangaContentType.UGOIRA, animated)
        api.novelPage(NovelChannel.FOLLOW, publicPage)
        api.novelPage(NovelChannel.FOLLOW, all, includePrivate = true)
        api.artworkRanking(day, exact)
        assertEquals(listOf(animated, publicPage, all, exact), requests.map { it.toString() })
    }

    @Test fun creatorRankingIgnoresInvalidAndMutedUsersWithoutRequiringArtwork() = runBlocking {
        val next = "https://app-api.pixiv.net/v1/user/recommended?offset=5"
        replies += """{"user_previews":[null,{},{"user":{"id":0}},{"is_muted":true,"user":{"id":3}},
            {"user":{"id":7}}],"next_url":"$next"}"""
        replies += """{"user_previews":null}"""
        val query = RankingBoard.USERS.request()
        val first = api.creatorRanking(query)
        assertEquals(7L, first.items.single().user?.id)
        assertEquals(next, first.nextPageUrl)
        assertTrue(api.creatorRanking(query, first.nextPageUrl).items.isEmpty())
        assertEquals(next, requests.last().toString())
    }

    @Test fun rankingSeparatesModeDateAndLocalDisplayWithoutInventingCursors() = runBlocking {
        val cursor = "https://app-api.pixiv.net/v1/illust/ranking?mode=day_manga&offset=30&x=%2B"
        val date = "2024-02-29"
        val manga = RankingBoard.MANGA.request(date = date)
        val novel = RankingBoard.NOVEL.request("day", date)
        replies += """{"illusts":[{"id":1}],"next_url":"$cursor"}"""
        replies += """{"novels":[{"id":2}]}"""
        replies += """{"illusts":[{"id":3}]}"""
        replies += """{"user_previews":[{"user":{"id":4}}]}"""
        replies += """{"illusts":[]}"""
        val first = api.artworkRanking(manga)
        assertEquals(2L, api.novelRanking(novel).items.single().id)
        assertEquals(3L, api.artworkRanking(manga, first.nextPageUrl).items.single().id)
        assertEquals(4L, api.creatorRanking(RankingBoard.USERS.request()).items.single().user?.id)
        api.artworkRanking(RankingBoard.AI.request())
        assertEquals("day_manga", requests[0].queryParameter("mode"))
        assertEquals(date, requests[0].queryParameter("date"))
        assertEquals("/v1/novel/ranking", requests[1].encodedPath)
        assertEquals(date, requests[1].queryParameter("date"))
        assertEquals(cursor, requests[2].toString())
        assertEquals("/v1/user/recommended", requests[3].encodedPath)
        assertEquals(0, requests[3].querySize)
        assertEquals("day_ai", requests[4].queryParameter("mode"))
        assertEquals(manga.displayKey(NovelLanguageFilter.ALL), manga.displayKey(NovelLanguageFilter.JAPANESE))
        assertNotEquals(novel.displayKey(NovelLanguageFilter.ALL), novel.displayKey(NovelLanguageFilter.JAPANESE))
        assertTrue(RankingBoard.WALLPAPER.acceptsSize(1920, 1080))
        assertFalse(RankingBoard.WALLPAPER.acceptsSize(1920, 1920))
        assertTrue(runCatching { api.artworkRanking(RankingBoard.AI.request("week")) }.isFailure)
        assertTrue(runCatching { api.artworkRanking(RankingBoard.ERA.request(date = "2025-02-29")) }.isFailure)
        assertTrue(runCatching { api.creatorRanking(RankingBoard.USERS.request(date = date)) }.isFailure)
        assertTrue(runCatching { api.creatorRanking(novel, cursor) }.isFailure)
        assertEquals(5, requests.size)
    }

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
        assertTrue(runCatching { api.novelPage(NovelChannel.WATCHLIST) }.isFailure)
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
