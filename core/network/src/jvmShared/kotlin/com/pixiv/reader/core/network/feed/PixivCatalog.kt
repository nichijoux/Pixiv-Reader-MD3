package com.pixiv.reader.core.network.feed

import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.userRequest
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.network.favorite.bookmarkTagNames
import com.pixiv.reader.core.network.model.creatorWork
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.search.searchChoices
import com.pixiv.reader.core.network.search.searchEntries
import com.pixiv.reader.core.network.search.suggestTagNames
import com.pixiv.reader.shared.*

/** App API 的下一页会自动附带当前会话，连同本地快照恢复的游标一起校验。 */
internal fun trustedCursor(value: String, host: String = "app-api.pixiv.net"): String {
    pageAddress(value, host)
    return value
}

private fun <T : Any> PageBatch<T>.page() = Page(rows.orEmpty().requireNoNulls(), cursor)

open class PixivCatalog<T : Any>(
    private val current: () -> AppRequests,
    private val showMasked: Boolean,
    private val entry: (Work, Illust?, Boolean?) -> T,
) : BrowseCatalog<T> {
    private fun row(work: Work, image: Illust? = null) = entry(work, image, work.bookmarked)

    private fun Pageable<Illust>.images() = rowBatch { if (it.id > 0) row(it.work(), it) else null }.page()
    private fun Pageable<Novel>.books() = rowBatch { if (it.id > 0) row(it.work()) else null }.page()

    override suspend fun fetch(query: Query, cursor: String?): Page<T> {
        val connection = current()
        val next = cursor?.let { trustedCursor(it) }
        return connection {
            val personal = query.userRequest(connection.uid)
            if (personal != null) userEntries(personal, next, ::row).page()
            else when (query.feed) {
                Feed.HOME, Feed.MANGA, Feed.RELATED -> artworkList(query, next).images()
                Feed.FOLLOWING -> artworkList(query, next).rowBatch { row(it.work(), it) }.page()
                Feed.NOVELS -> bookList(query, next).books()
                Feed.NOVEL_FOLLOWING -> bookList(query, next).rowBatch { row(it.work()) }.page()
                Feed.USER_RANK -> creatorRanking(query.rankingQuery(), next)
                    .rowBatch { it.creatorWork()?.let { creator -> row(creator) } }.page()
                in rankingFeeds -> rankingEntries(query.rankingQuery(), next, ::row)
                Feed.SEARCH, Feed.SEARCH_NOVELS, Feed.SEARCH_USERS -> searchEntries(query, next, entry).page()
                else -> error("Unsupported feed")
            }
        }
    }

    override suspend fun articles(cursor: String?) =
        current().invoke { articlePage(cursor).let { PageBatch(it.items, it.nextPageUrl) } }

    override suspend fun notifications(group: Long?, cursor: String?) = current().let { connection ->
        connection { notificationPage(connection.uid > 0, group, cursor).let { PageBatch(it.items, it.nextPageUrl) } }
    }

    override suspend fun watchlist(novels: Boolean, cursor: String?) =
        current().invoke { watches(novels, cursor, showMasked) }

    override suspend fun trending() = current().invoke { homeTags() }.map {
        val term = it.tag.orEmpty()
        Trend(term, it.translated_name ?: term)
    }

    override suspend fun suggestions(word: String) = current().invoke { suggestTagNames(word) }

    override suspend fun searchOptions() = current().invoke { searchChoices() }

    override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean) = current().let {
        it.bookmarkTagNames(it.uid, novel, privateOnly)
    }
}
