package com.pixiv.reader.core.network.novel

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.feed.checkedNovelSeries
import com.pixiv.reader.core.network.feed.verifySeriesCursor
import com.pixiv.reader.core.network.session.PixivRepository
import kotlinx.coroutines.CancellationException

/**
 * 系列分册全量拉取（last_order 游标循环分页），阅读器目录 / 部分下载 / 导出整系列共用。
 * 目录与导出共用分页上限，耗尽或游标无效时抛错，不把部分结果当作完整全集。
 */
suspend fun fetchAllSeriesChapters(
    pixivRepository: PixivRepository,
    seriesId: Long,
    onWatchState: (Boolean) -> Unit = {},
): List<Novel> {
    require(seriesId > 0)
    val client = pixivRepository.pixivApi
    val generation = client.session.snapshot().generation
    fun checkOwner() {
        if (client !== pixivRepository.pixivApi || client.session.snapshot().generation != generation) {
            throw CancellationException("Series session changed")
        }
    }
    return fetchAllSeriesPages(keyOf = Novel::id) { lastOrder ->
        checkOwner()
        val page = client.api.getNovelSeries(seriesId, lastOrder).checkedNovelSeries(seriesId)
        checkOwner()
        page.next_url?.takeIf(String::isNotBlank)?.let { verifySeriesCursor(it, seriesId, novel = true) }
        val detail = page.novel_series_detail
        if (lastOrder == null) detail?.watchlist_added?.let(onWatchState)
        SeriesChapterPage(page.items, page.next_url, detail?.content_count ?: 0)
    }
}

fun FeedFilter.acceptsChapter(book: Novel): Boolean =
    "novel:${book.id}" !in blockedWorks && accepts(
        book.isR18(), book.isAi(), book.is_muted == true || book.visible == false, book.user?.id, book.tags.orEmpty(),
    ) { it.displayName }

fun novelDirectory(fetch: suspend (Long) -> List<Novel>) =
    ChapterDirectory(Novel::id, FeedFilter::acceptsChapter) { SeriesContents(fetch(it), filtered = false) }

fun List<Novel>.visibleChapters(rules: FeedFilter): SeriesContents<Novel> =
    SeriesContents(this, filtered = false).visible(rules::acceptsChapter)

internal suspend fun <T : Any> fetchAllSeriesPages(
    maxPages: Int = 200,
    keyOf: (T) -> Any? = { it },
    fetchPage: suspend (Int?) -> SeriesChapterPage<T>,
): List<T> = readSeriesContents(maxPages = maxPages, keyOf = keyOf) { cursor ->
    val page = fetchPage(cursor?.toInt())
    val order = page.nextUrl?.takeIf(String::isNotBlank)?.let { url ->
        parseLastOrder(url)?.takeIf { it > 0 } ?: throw SeriesChapterPaginationException("系列分页缺少有效的 last_order")
    }
    page.copy(nextUrl = order?.toString())
}.chapters

private fun parseLastOrder(nextUrl: String): Int? {
    val query = nextUrl.substringAfter('?', "").substringBefore('#')
    val cursors = query.split('&').filter { it.substringBefore('=') == "last_order" }
    if (cursors.size != 1) return null
    return cursors.single().substringAfter('=', "").toIntOrNull()
}
