package com.pixiv.reader.core.data

import com.google.gson.reflect.TypeToken
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

enum class HomeFeed(internal val key: String) {
    RECOMMEND(FeedSnapshotStore.KEY_HOME_RECOMMEND),
    FOLLOW(FeedSnapshotStore.KEY_HOME_FOLLOW),
}

interface HomeFeedSource {
    suspend fun restoreHome(feed: HomeFeed, rules: FeedFilter): Pair<List<Illust>, String?>?
    suspend fun saveHome(feed: HomeFeed, rules: FeedFilter, items: List<Illust>, nextUrl: String?)
    suspend fun home(feed: HomeFeed): Pageable<Illust>
    suspend fun nextIllusts(url: String): Pageable<Illust>
    suspend fun restoreTags(): List<TrendingTag>?
    suspend fun trendingTags(): List<TrendingTag>
}

fun FeedFilter.accepts(art: Illust): Boolean = accepts(
    art.isR18(), art.isAi(), art.is_muted == true || art.visible == false, art.user?.id, art.tags.orEmpty(),
) { it.displayName }

fun FeedFilter.accepts(book: Novel): Boolean = accepts(
    book.isR18(), book.isAi(), book.is_muted == true || book.visible == false, book.user?.id, book.tags.orEmpty(),
) { it.displayName } && language.matchesNovel(book.language, book.title, book.caption)

class FeedRepository internal constructor(
    private val api: () -> AppApi,
    private val snapshots: FeedSnapshotStore,
) : HomeFeedSource {
    @Inject constructor(client: PixivRepository, snapshots: FeedSnapshotStore) : this({ client.api }, snapshots)

    private val illustType = object : TypeToken<List<Illust>>() {}.type
    private val novelType = object : TypeToken<List<Novel>>() {}.type
    private val tagType = object : TypeToken<List<TrendingTag>>() {}.type

    override suspend fun restoreHome(feed: HomeFeed, rules: FeedFilter) =
        snapshots.restore<Illust>(feed.key, illustType, rules)

    override suspend fun saveHome(feed: HomeFeed, rules: FeedFilter, items: List<Illust>, nextUrl: String?) {
        val visible = items.filter { rules.accepts(it) && "illust:${it.id}" !in rules.blockedWorks }
        snapshots.save(feed.key, visible, illustType, nextUrl, rules)
    }

    override suspend fun home(feed: HomeFeed): Pageable<Illust> = when (feed) {
        HomeFeed.RECOMMEND -> recommendedIllusts()
        HomeFeed.FOLLOW -> followingIllusts()
    }

    override suspend fun restoreTags() = snapshots.restore<TrendingTag>(FeedSnapshotStore.KEY_HOME_TAGS, tagType)
        ?.first?.map { it.copy(illust = null) }

    override suspend fun trendingTags(): List<TrendingTag> {
        // 首页热词只显示名称，不能随标签绕过过滤保存嵌套插画。
        val tags = api().getTrendingTags("illust").trend_tags.take(10).map { it.copy(illust = null) }
        snapshots.save(FeedSnapshotStore.KEY_HOME_TAGS, tags, tagType)
        return tags
    }

    suspend fun restoreNovels(rules: FeedFilter) = snapshots.restore<Novel>(FeedSnapshotStore.KEY_NOVEL_FEED, novelType, rules)

    suspend fun saveNovels(rules: FeedFilter, items: List<Novel>, nextUrl: String?) {
        val visible = items.filter { rules.accepts(it) && "novel:${it.id}" !in rules.blockedWorks }
        snapshots.save(FeedSnapshotStore.KEY_NOVEL_FEED, visible, novelType, nextUrl, rules)
    }

    suspend fun recommendedNovels(): Pageable<Novel> = api().getRecommendedNovels()
    suspend fun recommendedIllusts(): Pageable<Illust> = api().getRecommendedIllusts(includeRanking = true)
    suspend fun recommendedManga(): Pageable<Illust> = api().getRecommendedManga()

    // 没有专门的动图推荐接口，按高频标签搜索并显式指定最新排序。
    suspend fun recentUgoira(): Pageable<Illust> =
        api().searchIllusts(word = "動画", sort = "date_desc", contentType = "ugoira")

    suspend fun followingIllusts(): Pageable<Illust> = api().getFollowingIllusts("all")
    suspend fun followingNovels(restrict: String): Pageable<Novel> = api().getFollowingNovels(restrict)
    override suspend fun nextIllusts(url: String): Pageable<Illust> = api().getNextIllusts(url)
    suspend fun nextNovels(url: String): Pageable<Novel> = api().getNextNovels(url)

    suspend fun novelWatchlist() = api().getWatchlistNovel()
    suspend fun mangaWatchlist() = api().getWatchlistManga()
    suspend fun nextWatchlist(url: String) = api().getNextWatchlist(url)
}
