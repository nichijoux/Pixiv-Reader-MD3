package com.pixiv.reader.core.network.novel

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.network.session.PixivRepository

/**
 * 系列分册全量拉取（last_order 游标循环分页），阅读器目录 / 部分下载 / 导出整系列共用。
 * maxPages 仅防御无底系列；上限耗尽或游标无效时抛错，不把部分结果当作完整全集。
 */
suspend fun fetchAllSeriesChapters(
    pixivRepository: PixivRepository,
    seriesId: Long,
    maxPages: Int = 20,
): List<Novel> = fetchAllSeriesPages(maxPages) { lastOrder ->
    val response = pixivRepository.api.getNovelSeries(seriesId, lastOrder)
    SeriesChapterPage(response.novels.orEmpty(), response.next_url)
}

internal data class SeriesChapterPage<T>(val items: List<T>, val nextUrl: String?)

internal class SeriesChapterPaginationException(message: String) : IllegalStateException(message)

internal suspend fun <T> fetchAllSeriesPages(
    maxPages: Int,
    fetchPage: suspend (Int?) -> SeriesChapterPage<T>,
): List<T> {
    require(maxPages > 0) { "maxPages must be positive" }
    val result = mutableListOf<T>()
    val visitedCursors = mutableSetOf<Int>()
    var lastOrder: Int? = null

    repeat(maxPages) {
        val response = fetchPage(lastOrder)
        result.addAll(response.items)
        val nextUrl = response.nextUrl?.takeIf(String::isNotBlank) ?: return result
        val nextOrder = parseLastOrder(nextUrl)
            ?: throw SeriesChapterPaginationException("系列分页 next_url 缺少有效 last_order: $nextUrl")
        if (nextOrder == lastOrder || !visitedCursors.add(nextOrder)) {
            throw SeriesChapterPaginationException("系列分页游标重复或停滞: $nextOrder")
        }
        lastOrder = nextOrder
    }
    throw SeriesChapterPaginationException("系列超过 $maxPages 页仍有后续分页")
}

private fun parseLastOrder(nextUrl: String): Int? {
    val query = nextUrl.substringAfter('?', "").substringBefore('#')
    val cursors = query.split('&').filter { it.substringBefore('=') == "last_order" }
    if (cursors.size != 1) return null
    return cursors.single().substringAfter('=', "").toIntOrNull()
}
