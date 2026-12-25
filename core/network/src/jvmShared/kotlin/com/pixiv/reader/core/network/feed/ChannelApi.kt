package com.pixiv.reader.core.network.feed

import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi

enum class HomeFeed { RECOMMEND, FOLLOW }

suspend fun AppApi.homePage(feed: HomeFeed, cursor: String? = null): Pageable<Illust> = when {
    cursor != null -> getNextIllusts(cursor)
    feed == HomeFeed.FOLLOW -> getFollowingIllusts("all")
    else -> getRecommendedIllusts(includeRanking = true)
}

// 热词只展示名称，旧快照与在线响应都不能借标签携带未过滤的插画。
fun List<TrendingTag?>.homeTags(): List<TrendingTag> = asSequence().mapNotNull { item ->
    val term = item?.tag?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    TrendingTag(term, item.translated_name?.trim()?.takeIf { it.isNotEmpty() })
}.distinctBy { it.tag }.take(10).toList()

suspend fun AppApi.homeTags() = getTrendingTags("illust").trend_tags.orEmpty().homeTags()
