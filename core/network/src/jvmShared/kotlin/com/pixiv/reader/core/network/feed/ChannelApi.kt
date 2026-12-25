package com.pixiv.reader.core.network.feed

import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery

enum class HomeFeed { RECOMMEND, FOLLOW }

suspend fun AppApi.homePage(feed: HomeFeed, cursor: String? = null): Pageable<Illust> = when {
    cursor != null -> getNextIllusts(cursor)
    feed == HomeFeed.FOLLOW -> getFollowingIllusts("all")
    else -> getRecommendedIllusts(includeRanking = true)
}

suspend fun AppApi.artworkPage(type: MangaContentType, cursor: String? = null): Pageable<Illust> = when {
    cursor != null -> getNextIllusts(cursor)
    type == MangaContentType.MANGA -> getRecommendedManga()
    // 没有独立动图推荐接口，保留带内容类型的最新搜索。
    type == MangaContentType.UGOIRA -> searchIllusts(word = "動画", sort = "date_desc", contentType = "ugoira")
    else -> homePage(HomeFeed.RECOMMEND)
}

suspend fun AppApi.novelPage(
    channel: NovelChannel, cursor: String? = null, includePrivate: Boolean = false,
): Pageable<Novel> {
    require(channel != NovelChannel.WATCHLIST)
    if (cursor != null) return getNextNovels(cursor)
    return if (channel == NovelChannel.RECOMMEND) getRecommendedNovels()
    else getFollowingNovels(if (includePrivate) "all" else "public")
}

suspend fun AppApi.watchPage(novels: Boolean, cursor: String? = null) = when {
    cursor != null -> getNextWatchlist(cursor)
    novels -> getWatchlistNovel()
    else -> getWatchlistManga()
}

// 热词只展示名称，旧快照与在线响应都不能借标签携带未过滤的插画。
fun List<TrendingTag?>.homeTags(): List<TrendingTag> = asSequence().mapNotNull { item ->
    val term = item?.tag?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    TrendingTag(term, item.translated_name?.trim()?.takeIf { it.isNotEmpty() })
}.distinctBy { it.tag }.take(10).toList()

suspend fun AppApi.homeTags() = getTrendingTags("illust").trend_tags.orEmpty().homeTags()

suspend fun AppApi.artworkRanking(query: RankingQuery, cursor: String? = null) = with(query) {
    require(board != RankingBoard.NOVEL && board != RankingBoard.USERS)
    if (cursor == null) getRanking(mode, date) else getNextIllusts(cursor)
}

suspend fun AppApi.novelRanking(query: RankingQuery, cursor: String? = null) = with(query) {
    require(board == RankingBoard.NOVEL)
    if (cursor == null) getRankingNovels(mode, date) else getNextNovels(cursor)
}

suspend fun AppApi.creatorRanking(query: RankingQuery, cursor: String? = null) = with(query) {
    require(board == RankingBoard.USERS)
    if (cursor == null) getRecommendedUsers() else getNextUsers(cursor)
}
