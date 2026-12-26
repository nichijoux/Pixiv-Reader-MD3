package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.network.model.InboxItem
import com.pixiv.reader.feature.notification.InboxController

data class Trend(val term: String, val label: String)

enum class HomeFeed(val query: Query) {
    RECOMMEND(Query(Feed.HOME)),
    FOLLOW(Query(Feed.FOLLOWING)),
}

fun NovelChannel.query(includePrivate: Boolean = false) = when (this) {
    NovelChannel.RECOMMEND -> Query(Feed.NOVELS)
    NovelChannel.FOLLOW -> Query(Feed.NOVEL_FOLLOWING, target = if (includePrivate) "" else "public")
    NovelChannel.WATCHLIST -> Query(Feed.WATCH_NOVELS)
}

fun Query.channelRules(rules: FeedFilter) = when (feed) {
    Feed.NOVELS -> NovelChannel.RECOMMEND.filter(rules)
    Feed.NOVEL_FOLLOWING -> NovelChannel.FOLLOW.filter(rules)
    Feed.WATCH_NOVELS -> NovelChannel.WATCHLIST.filter(rules)
    else -> rules.withoutNovelLanguage()
}

val Query.artworkType: MangaContentType get() = when {
    feed == Feed.MANGA -> MangaContentType.MANGA
    contentType == "ugoira" -> MangaContentType.UGOIRA
    else -> MangaContentType.ILLUST
}

fun MangaContentType.query() = when (this) {
    MangaContentType.MANGA -> Query(Feed.MANGA)
    MangaContentType.UGOIRA -> Query(Feed.HOME, contentType = "ugoira")
    MangaContentType.ILLUST -> Query(Feed.HOME)
}

fun RankingQuery.query() = Query(
    rankingBoards.entries.first { it.value == board }.key, sort = mode, date = date.orEmpty(),
)

// 信息流保留各端需要的作品载荷。通知和专题有独立的游标与点击语义，不借用作品卡片。
interface BrowseCatalog<T> {
    suspend fun fetch(query: Query, cursor: String? = null): Page<T>
    suspend fun articles(cursor: String?): PageBatch<ArticlePreview>
    suspend fun notifications(group: Long?, cursor: String?): PageBatch<InboxItem>
    suspend fun watchlist(novels: Boolean, cursor: String?): PageBatch<Work>
    suspend fun trending(): List<Trend>
    suspend fun suggestions(word: String): List<String>
    suspend fun searchOptions(): SearchOptions
    suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean): List<String>
}

fun BrowseCatalog<*>.articleChannel() =
    FeedChannel(PageController(keyOf = ArticlePreview::id), fetch = ::articles)

fun BrowseCatalog<*>.inbox(group: Long?, title: String?, current: () -> Boolean) =
    InboxController(group, title, current, ::notifications)

suspend fun <T> BrowseCatalog<T>.userPage(request: UserListRequest, cursor: String?) =
    fetch(request.query(), cursor).window()
