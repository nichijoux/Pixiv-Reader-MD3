package com.pixiv.reader.core.data

import com.google.gson.reflect.TypeToken
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.core.network.feed.artworkPage
import com.pixiv.reader.core.network.feed.homePage
import com.pixiv.reader.core.network.feed.homeTags
import com.pixiv.reader.core.network.feed.novelPage
import com.pixiv.reader.core.network.feed.watchPage
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

typealias HomeFeed = com.pixiv.reader.core.network.feed.HomeFeed

private val HomeFeed.key get() = when (this) {
    HomeFeed.RECOMMEND -> FeedSnapshotStore.KEY_HOME_RECOMMEND
    HomeFeed.FOLLOW -> FeedSnapshotStore.KEY_HOME_FOLLOW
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

    override suspend fun home(feed: HomeFeed) = api().homePage(feed)

    override suspend fun restoreTags() = snapshots.restore<TrendingTag>(FeedSnapshotStore.KEY_HOME_TAGS, tagType)
        ?.first?.homeTags()

    override suspend fun trendingTags(): List<TrendingTag> {
        val tags = api().homeTags()
        snapshots.save(FeedSnapshotStore.KEY_HOME_TAGS, tags, tagType)
        return tags
    }

    suspend fun restoreNovels(rules: FeedFilter) = snapshots.restore<Novel>(FeedSnapshotStore.KEY_NOVEL_FEED, novelType, rules)

    suspend fun saveNovels(rules: FeedFilter, items: List<Novel>, nextUrl: String?) {
        val visible = items.filter { rules.accepts(it) && "novel:${it.id}" !in rules.blockedWorks }
        snapshots.save(FeedSnapshotStore.KEY_NOVEL_FEED, visible, novelType, nextUrl, rules)
    }

    suspend fun novels(channel: NovelChannel, includePrivate: Boolean = false) =
        api().novelPage(channel, includePrivate = includePrivate)
    suspend fun artwork(type: MangaContentType, cursor: String? = null) = api().artworkPage(type, cursor)

    override suspend fun nextIllusts(url: String): Pageable<Illust> = api().getNextIllusts(url)
    suspend fun nextNovels(url: String): Pageable<Novel> = api().getNextNovels(url)

    suspend fun novelWatchlist() = api().watchPage(novels = true)
    suspend fun mangaWatchlist() = api().watchPage(novels = false)
    suspend fun nextWatchlist(novels: Boolean, url: String) = api().watchPage(novels, url)
}
