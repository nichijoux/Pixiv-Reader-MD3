package com.pixiv.reader.core.data

import com.google.gson.reflect.TypeToken
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

enum class HomeFeed(internal val key: String) {
    RECOMMEND(FeedSnapshotStore.KEY_HOME_RECOMMEND),
    FOLLOW(FeedSnapshotStore.KEY_HOME_FOLLOW),
}

interface HomeFeedSource {
    suspend fun restoreHome(feed: HomeFeed): Pair<List<Illust>, String?>?
    suspend fun home(feed: HomeFeed): Pageable<Illust>
    suspend fun nextIllusts(url: String): Pageable<Illust>
    suspend fun restoreTags(): List<TrendingTag>?
    suspend fun trendingTags(): List<TrendingTag>
}

class FeedRepository internal constructor(
    private val api: () -> AppApi,
    private val snapshots: FeedSnapshotStore,
) : HomeFeedSource {
    @Inject constructor(client: PixivRepository, snapshots: FeedSnapshotStore) : this({ client.api }, snapshots)

    private val illustType = object : TypeToken<List<Illust>>() {}.type
    private val novelType = object : TypeToken<List<Novel>>() {}.type
    private val tagType = object : TypeToken<List<TrendingTag>>() {}.type

    override suspend fun restoreHome(feed: HomeFeed) = snapshots.restore<Illust>(feed.key, illustType)

    override suspend fun home(feed: HomeFeed): Pageable<Illust> {
        val page = when (feed) {
            HomeFeed.RECOMMEND -> recommendedIllusts()
            HomeFeed.FOLLOW -> followingIllusts()
        }
        snapshots.save(feed.key, page.items, illustType, page.nextPageUrl)
        return page
    }

    override suspend fun restoreTags() = snapshots.restore<TrendingTag>(FeedSnapshotStore.KEY_HOME_TAGS, tagType)?.first

    override suspend fun trendingTags(): List<TrendingTag> {
        val tags = api().getTrendingTags("illust").trend_tags.take(10)
        snapshots.save(FeedSnapshotStore.KEY_HOME_TAGS, tags, tagType)
        return tags
    }

    suspend fun restoreNovels() = snapshots.restore<Novel>(FeedSnapshotStore.KEY_NOVEL_FEED, novelType)

    suspend fun recommendedNovels(): Pageable<Novel> = api().getRecommendedNovels().also { page ->
        snapshots.save(FeedSnapshotStore.KEY_NOVEL_FEED, page.items, novelType, page.nextPageUrl)
    }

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
