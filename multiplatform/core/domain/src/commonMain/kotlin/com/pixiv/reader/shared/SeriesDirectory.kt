package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.matchesBlock
import com.pixiv.reader.core.common.config.ContentFilterConfig

data class SeriesDirectory(val chapters: List<Chapter>, val filtered: Boolean, val watched: Boolean? = null)

fun Work.allowedBy(settings: Preferences): Boolean =
    ContentFilterConfig(settings.hideAdult, settings.hideAi).acceptsWork(adult, ai) &&
        !matchesBlock(
            muted, if (isImage || isNovel) blockKey else null, creator.id, tags,
            settings.blockedWorks, settings.blockedUsers, settings.mutedTags, normalized = false,
        ) { it }

/** 阅读器和整本下载使用同一份去重、过滤和分页规则。目录不完整时不得把部分章节当成整本。 */
suspend fun Catalog.seriesDirectory(series: Long, settings: Preferences): SeriesDirectory {
    require(series > 0)
    val entries = linkedMapOf<Long, Chapter>()
    val visited = mutableSetOf<String>()
    var cursor: String? = null
    var filtered = false
    var number = 0
    var watched: Boolean? = null
    do {
        val page = fetch(Query(Feed.SERIES, id = series), cursor)
        if (watched == null) watched = page.watched
        for (item in page.items) {
            if (item.id in entries) continue
            if (!item.isNovel || item.id <= 0 || !item.allowedBy(settings)) {
                filtered = true
                continue
            }
            entries[item.id] = Chapter(item.id, item.title, ++number, item.wordCount)
        }
        cursor = page.cursor?.takeIf { it.isNotBlank() }
        check(number <= 5000 && (cursor == null || visited.add(cursor) && visited.size <= 500))
    } while (cursor != null)
    return SeriesDirectory(entries.values.toList(), filtered, watched)
}
