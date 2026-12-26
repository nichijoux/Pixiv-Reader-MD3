package com.pixiv.reader.core.network.feed

import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.artworkType
import com.pixiv.reader.shared.rankedWorks
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.model.watchWork
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.network.model.InboxItem
import com.pixiv.reader.core.network.model.toInboxItem
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup

// 续页 URL 会由当前客户端附带对应站点会话，校验后仍原样传递游标。
internal fun pageAddress(value: String, host: String = "app-api.pixiv.net") = value.toHttpUrl().also {
    require(it.isHttps && it.host == host && it.port == 443 &&
        it.username.isEmpty() && it.password.isEmpty() && it.fragment == null)
}

// 游标可能省略首请求参数或由站点补齐当天日期。已指定的查询条件不能被续页改写。
internal fun String.pageFor(path: String, vararg parameters: Pair<String, String?>): String {
    val url = pageAddress(this)
    require(url.encodedPath == path)
    for ((name, value) in parameters) {
        if (value != null) require(url.queryParameterValues(name).all { it == value })
    }
    return this
}

internal inline fun <A, B : Any> Pageable<A>.projectItems(mapper: (A) -> B?): Pageable<B> {
    val projected = items.orEmpty().filterNotNull().mapNotNull(mapper)
    val cursor = nextPageUrl?.takeIf { it.isNotBlank() }
    return object : Pageable<B> {
        override val items = projected
        override val nextPageUrl = cursor
    }
}

suspend fun AppApi.notificationPage(signedIn: Boolean, groupId: Long?, cursor: String? = null): Pageable<InboxItem> {
    check(signedIn)
    require(groupId == null || groupId > 0)
    val page = when {
        cursor != null -> {
            val url = pageAddress(cursor)
            val ids = url.queryParameterValues("notification_id")
            if (groupId == null) {
                require(url.encodedPath == "/v1/notification/list" && ids.isEmpty())
            } else {
                require(url.encodedPath == "/v1/notification/view-more" && ids.singleOrNull()?.toLongOrNull() == groupId)
            }
            getNextNotifications(cursor)
        }
        groupId != null -> getNotificationMore(groupId)
        else -> getNotifications()
    }
    return page.projectItems { item -> item.takeIf { it.id > 0L }?.toInboxItem() }
}

suspend fun AppApi.articlePage(cursor: String? = null): Pageable<ArticlePreview> {
    val response = if (cursor == null) getArticles("all")
    else getNextArticles(cursor.pageFor("/v1/spotlight/articles", "category" to "all"))
    return response.projectItems { item ->
        if (item.id <= 0L) return@projectItems null
        val link = item.article_url?.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty()
        }
        ArticlePreview(
            id = item.id,
            title = item.pure_title?.trim()?.takeIf(String::isNotEmpty)
                ?: Jsoup.parseBodyFragment(item.title.orEmpty()).text(),
            thumbnail = item.thumbnail,
            category = item.subcategory_label?.takeIf(String::isNotBlank) ?: item.category,
            published = item.publish_date,
            link = link?.toString(),
        )
    }
}

typealias HomeFeed = com.pixiv.reader.shared.HomeFeed

suspend fun AppApi.artworkList(query: Query, cursor: String?) = when (query.feed) {
    Feed.FOLLOWING -> homePage(HomeFeed.FOLLOW, cursor)
    Feed.RELATED -> relatedArtwork(query.id, cursor)
    Feed.HOME, Feed.MANGA -> artworkPage(query.artworkType, cursor)
    else -> error("Invalid image feed")
}

suspend fun AppApi.bookList(query: Query, cursor: String?) = when (query.feed) {
    Feed.NOVELS -> novelPage(NovelChannel.RECOMMEND, cursor)
    Feed.NOVEL_FOLLOWING -> novelPage(NovelChannel.FOLLOW, cursor, includePrivate = query.target.isEmpty())
    else -> error("Invalid novel feed")
}

suspend fun AppApi.homePage(feed: HomeFeed, cursor: String? = null): Pageable<Illust> = when {
    cursor != null && feed == HomeFeed.FOLLOW ->
        getNextIllusts(cursor.pageFor("/v2/illust/follow", "restrict" to "all"))
    cursor != null -> getNextIllusts(cursor.pageFor("/v1/illust/recommended"))
    feed == HomeFeed.FOLLOW -> getFollowingIllusts("all")
    else -> getRecommendedIllusts(includeRanking = true)
}

suspend fun AppApi.artworkPage(type: MangaContentType, cursor: String? = null): Pageable<Illust> = when {
    type == MangaContentType.ILLUST -> homePage(HomeFeed.RECOMMEND, cursor)
    cursor != null && type == MangaContentType.MANGA -> getNextIllusts(cursor.pageFor("/v1/manga/recommended"))
    cursor != null -> getNextIllusts(
        cursor.pageFor("/v1/search/illust", "content_type" to "ugoira", "word" to "動画", "sort" to "date_desc"),
    )
    type == MangaContentType.MANGA -> getRecommendedManga()
    // 没有独立动图推荐接口，保留带内容类型的最新搜索。
    else -> searchIllusts(word = "動画", sort = "date_desc", contentType = "ugoira")
}

suspend fun AppApi.novelPage(
    channel: NovelChannel, cursor: String? = null, includePrivate: Boolean = false,
): Pageable<Novel> {
    require(channel != NovelChannel.WATCHLIST)
    if (channel == NovelChannel.RECOMMEND) {
        return if (cursor == null) getRecommendedNovels() else getNextNovels(cursor.pageFor("/v1/novel/recommended"))
    }
    val visibility = if (includePrivate) "all" else "public"
    return if (cursor == null) getFollowingNovels(visibility)
    else getNextNovels(cursor.pageFor("/v1/novel/follow", "restrict" to visibility))
}

suspend fun AppApi.watchPage(novels: Boolean, cursor: String? = null) = when {
    cursor != null -> {
        val path = if (novels) "/v1/watchlist/novel" else "/v1/watchlist/manga"
        require(pageAddress(cursor).encodedPath == path)
        getNextWatchlist(cursor)
    }
    novels -> getWatchlistNovel()
    else -> getWatchlistManga()
}.projectItems { it.takeIf { row -> row.id > 0 || row.isMasked } }

suspend fun AppApi.watches(novels: Boolean, cursor: String?, showMasked: Boolean) =
    watchPage(novels, cursor).let { page ->
        PageBatch(page.items.mapNotNull { row ->
            if (showMasked || !row.isMasked) row.watchWork(novels) else null
        }, page.nextPageUrl)
    }

// 热词只展示名称，旧快照与在线响应都不能借标签携带未过滤的插画。
fun List<TrendingTag?>.homeTags(): List<TrendingTag> = asSequence().mapNotNull { item ->
    val term = item?.tag?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    TrendingTag(term, item.translated_name?.trim()?.takeIf { it.isNotEmpty() })
}.distinctBy { it.tag }.take(10).toList()

suspend fun AppApi.homeTags() = getTrendingTags("illust").trend_tags.orEmpty().homeTags()

suspend fun AppApi.artworkRanking(query: RankingQuery, cursor: String? = null) = with(query) {
    require(board != RankingBoard.NOVEL && board != RankingBoard.USERS)
    if (cursor == null) getRanking(mode, date)
    else getNextIllusts(cursor.pageFor("/v1/illust/ranking", "mode" to mode, "date" to date))
}

suspend fun AppApi.novelRanking(query: RankingQuery, cursor: String? = null) = with(query) {
    require(board == RankingBoard.NOVEL)
    if (cursor == null) getRankingNovels(mode, date)
    else getNextNovels(cursor.pageFor("/v1/novel/ranking", "mode" to mode, "date" to date))
}

suspend fun <T : Any> AppApi.rankingEntries(
    query: RankingQuery,
    cursor: String?,
    entry: (Work, Illust?) -> T,
) = if (query.board == RankingBoard.NOVEL) {
    val page = novelRanking(query, cursor)
    rankedWorks(page.items, page.nextPageUrl, { work, _ -> entry(work, null) }, Novel::work)
} else {
    val page = artworkRanking(query, cursor)
    rankedWorks(page.items, page.nextPageUrl, entry, Illust::work)
}

suspend fun AppApi.creatorRanking(query: RankingQuery, cursor: String? = null) = with(query) {
    require(board == RankingBoard.USERS)
    val page = if (cursor == null) getRecommendedUsers() else getNextUsers(cursor.pageFor("/v1/user/recommended"))
    page.visibleUsers()
}
