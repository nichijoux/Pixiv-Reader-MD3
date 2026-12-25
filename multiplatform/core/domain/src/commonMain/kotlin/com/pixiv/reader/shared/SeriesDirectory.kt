package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.matchesBlock
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.network.novel.SeriesChapterPage
import com.pixiv.reader.core.network.novel.SeriesContents
import com.pixiv.reader.core.network.novel.readSeriesContents

typealias SeriesDirectory = SeriesContents<Chapter>

fun Work.allowedBy(settings: Preferences): Boolean =
    ContentFilterConfig(settings.hideAdult, settings.hideAi).acceptsWork(adult, ai) &&
        !matchesBlock(
            muted, if (isImage || isNovel) blockKey else null, creator.id, tags,
            settings.blockedWorks, settings.blockedUsers, settings.mutedTags, normalized = false,
        ) { it }

/** 阅读器和整本下载使用同一份去重、过滤和分页规则。目录不完整时不得把部分章节当成整本。 */
suspend fun Catalog.seriesDirectory(series: Long, settings: Preferences): SeriesDirectory {
    require(series > 0)
    val all = readSeriesContents<Work>(
        maxPages = 501,
        maxChapters = 5000,
        keyOf = { row -> row.id.takeIf { it > 0 && row.isNovel && (row.seriesId == null || row.seriesId == series) } },
    ) { cursor ->
        val page = fetch(Query(Feed.SERIES, id = series), cursor)
        val header = page.series
        require(header == null || header.kind == Kind.SERIES && header.novelSeries && header.id == series)
        SeriesChapterPage(page.items, page.cursor, header?.pageCount ?: 0, page.watched)
    }
    val visible = all.visible { it.allowedBy(settings) }
    val entries = visible.chapters.mapIndexed { index, row -> Chapter(row.id, row.title, index + 1, row.wordCount) }
    return SeriesDirectory(entries, visible.filtered, visible.watched)
}
