package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.common.model.selectState
import com.pixiv.reader.feature.follow.data.FollowStream
import com.pixiv.reader.feature.follow.data.FollowTimeline
import com.pixiv.reader.feature.follow.data.mergeFollowing

fun Preferences.feedFilter(query: Query) = FeedFilter(
    content = ContentFilterConfig(hideAdult, hideAi),
    mutedTags = FeedFilter.normalizedTags(mutedTags.asSequence()),
    blockedUsers = blockedUsers.toSet(),
    language = NovelLanguageFilter.from(novelDefaultLanguage),
    blockedWorks = blockedWorks,
).let { rules ->
    when (query.feed) {
        Feed.NOVELS -> NovelChannel.RECOMMEND.filter(rules)
        Feed.NOVEL_FOLLOWING -> NovelChannel.FOLLOW.filter(rules)
        Feed.WATCH_NOVELS -> NovelChannel.WATCHLIST.filter(rules)
        else -> rules.withoutNovelLanguage()
    }
}

fun FeedFilter.accepts(query: Query, work: Work): Boolean =
    accepts(work.adult, work.ai, work.muted, work.creator.id, work.tags) { it } &&
        (query.feed != Feed.HOME || query.contentType.isBlank() || query.contentType == work.kind.name.lowercase()) &&
        (query.feed != Feed.NOVELS || language.matchesNovel(work.language, work.title, work.caption))

fun Catalog.following(author: Long, rules: FeedFilter): FollowTimeline<Work, Work, Work> {
    fun stream(query: Query, novel: Boolean) = FollowStream<Work>(
        Work::id, { work ->
            work.id > 0 && (if (novel) work.isNovel else work.isImage) &&
                (author == 0L || work.creator.id == author) && rules.accepts(query, work)
        },
    ) { cursor -> fetch(query, cursor).let { it.items to it.cursor } }

    return FollowTimeline(
        art = stream(if (author == 0L) Query(Feed.FOLLOWING) else Query(Feed.USER_WORKS, id = author), false),
        books = stream(if (author == 0L) Query(Feed.NOVEL_FOLLOWING) else Query(Feed.USER_NOVELS, id = author), true),
        manga = if (author == 0L) null else stream(Query(Feed.USER_WORKS, id = author, contentType = "manga"), false),
    ) { artwork, novels -> mergeFollowing(artwork, novels, Work::id, Work::date) }
}

data class FeedState(
    val items: List<Work> = emptyList(),
    val cursor: String? = null,
    val busy: Boolean = false,
    val error: Boolean = false,
    val loaded: Boolean = false,
    val ranks: Map<String, Int> = emptyMap(),
    val rankCount: Int = 0,
    val series: Work? = null,
)

private val cachedFeeds = setOf(Feed.HOME, Feed.MANGA, Feed.NOVELS, Feed.FOLLOWING)

class FeedController(
    query: Query, catalog: Catalog, library: Library, rules: FeedFilter,
) : FeedChannel<Work>(
    pages = PageController(query.feed in rankingFeeds, { rules.accepts(query, it) }, Work::key),
    restore = if (query.feed !in cachedFeeds) null else ({
        library.restore(query, rules)?.let { PageBatch(it.items, it.cursor) }
    }),
    save = if (query.feed !in cachedFeeds) null else ({ items, cursor ->
        library.snapshot(query, Page(items, cursor), rules)
    }),
    showRefreshError = true,
    fetch = { cursor ->
        val result = when (query.feed) {
            Feed.LATER, Feed.HISTORY -> library.list(query, cursor)
            else -> catalog.fetch(query, cursor)
        }
        PageBatch(result.rankSlots ?: result.items, result.cursor, result.series)
    },
) {
    constructor(
        query: Query, catalog: Catalog, library: Library, filter: ContentFilterConfig,
        mutedTags: Set<String> = emptySet(), blockedUsers: Set<Long> = emptySet(),
        language: NovelLanguageFilter = NovelLanguageFilter.ALL,
    ) : this(query, catalog, library, FeedFilter(filter, mutedTags, blockedUsers, language))

    private val ranked = query.feed in rankingFeeds
    val state = pages.state.selectState { page ->
        FeedState(
            items = page.items, cursor = page.cursor, busy = page.busy, error = page.failure != null,
            loaded = page.hasPage || page.failure != null,
            ranks = if (!ranked) emptyMap() else buildMap {
                page.items.forEachIndexed { index, work -> put(work.key, page.ranks[index]) }
            },
            rankCount = if (ranked) page.rawCount else 0, series = page.header,
        )
    }

    fun update(work: Work) = pages.update(work)
}
