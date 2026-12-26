package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController

fun Preferences.feedFilter(query: Query) = query.channelRules(settings.feedFilter(localFilters()))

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
        result.window(result.series)
    },
) {
    constructor(
        query: Query, catalog: Catalog, library: Library, filter: ContentFilterConfig,
        mutedTags: Set<String> = emptySet(), blockedUsers: Set<Long> = emptySet(),
        language: NovelLanguageFilter = NovelLanguageFilter.ALL,
    ) : this(query, catalog, library, FeedFilter(filter, mutedTags, blockedUsers, language))
}
