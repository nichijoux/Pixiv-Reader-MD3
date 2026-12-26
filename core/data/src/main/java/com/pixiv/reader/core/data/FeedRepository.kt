package com.pixiv.reader.core.data

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.network.feed.followingEntries
import com.pixiv.reader.shared.Query
import com.google.gson.reflect.TypeToken
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.snapshotRows
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.core.network.feed.artworkPage
import com.pixiv.reader.core.network.feed.homePage
import com.pixiv.reader.core.network.feed.homeTags
import com.pixiv.reader.core.network.feed.novelPage
import com.pixiv.reader.core.network.feed.watches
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
    suspend fun home(feed: HomeFeed, cursor: String? = null): Pageable<Illust>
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
    private val current: () -> AppRequests,
    private val snapshots: FeedSnapshotStore,
) : HomeFeedSource {
    @Inject constructor(client: PixivRepository, snapshots: FeedSnapshotStore) : this({ client.request }, snapshots)
    private val request get() = current()

    private val illustType = object : TypeToken<List<Illust>>() {}.type
    private val novelType = object : TypeToken<List<Novel>>() {}.type
    private val tagType = object : TypeToken<List<TrendingTag>>() {}.type

    override suspend fun restoreHome(feed: HomeFeed, rules: FeedFilter) =
        snapshots.restore<Illust>(feed.key, illustType, rules)

    override suspend fun saveHome(feed: HomeFeed, rules: FeedFilter, items: List<Illust>, nextUrl: String?) {
        val visible = rules.snapshotRows(items, { "illust:${it.id}" }) { rules.accepts(it) }
        snapshots.save(feed.key, visible, illustType, nextUrl, rules)
    }

    override suspend fun home(feed: HomeFeed, cursor: String?) = request { homePage(feed, cursor) }

    override suspend fun restoreTags() = snapshots.restore<TrendingTag>(FeedSnapshotStore.KEY_HOME_TAGS, tagType)
        ?.first?.homeTags()

    override suspend fun trendingTags(): List<TrendingTag> {
        val tags = request { homeTags() }
        snapshots.save(FeedSnapshotStore.KEY_HOME_TAGS, tags, tagType)
        return tags
    }

    suspend fun restoreNovels(rules: FeedFilter) = snapshots.restore<Novel>(FeedSnapshotStore.KEY_NOVEL_FEED, novelType, rules)

    suspend fun saveNovels(rules: FeedFilter, items: List<Novel>, nextUrl: String?) {
        val visible = rules.snapshotRows(items, { "novel:${it.id}" }) { rules.accepts(it) }
        snapshots.save(FeedSnapshotStore.KEY_NOVEL_FEED, visible, novelType, nextUrl, rules)
    }

    suspend fun novels(channel: NovelChannel, cursor: String? = null, includePrivate: Boolean = false) =
        request { novelPage(channel, cursor, includePrivate) }
    suspend fun artwork(type: MangaContentType, cursor: String? = null) = request { artworkPage(type, cursor) }

    suspend fun following(query: Query, owner: Long, cursor: String?) =
        request { followingEntries(query, owner, cursor, ::UserEntry) }

    suspend fun watchlist(novels: Boolean, cursor: String?) = request { watches(novels, cursor, showMasked = true) }
}
