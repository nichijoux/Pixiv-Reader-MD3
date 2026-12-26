package com.pixiv.reader.core.network.novel

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.novel.export.planExportChapters
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

fun FeedFilter.acceptsVolume(work: Work) =
    work.blockKey !in blockedWorks && accepts(work.adult, work.ai, work.muted, work.creator.id, work.tags) { it }

data class SeriesChapterPage<T>(
    val items: List<T>,
    val nextUrl: String?,
    val expected: Int = 0,
    val watched: Boolean? = null,
)

class SeriesChapterPaginationException(message: String) : IllegalStateException(message)

data class SeriesSelection<T>(val chapters: List<T>, val whole: Boolean)

// 只有确认游标耗尽且分册数相符的目录可以用于整本下载。过滤只改变可读范围，不改变完整性核对。
data class SeriesContents<T>(val chapters: List<T>, val filtered: Boolean, val watched: Boolean? = null) {
    val canExportWhole get() = !filtered && chapters.isNotEmpty()

    fun select(ids: Collection<Long>?, idOf: (T) -> Long): SeriesSelection<T>? {
        val ordered = planExportChapters(chapters, ids, idOf) ?: return null
        return SeriesSelection(ordered, whole = ids == null && canExportWhole)
    }

    fun visible(accepts: (T) -> Boolean): SeriesContents<T> {
        val visible = chapters.filter(accepts)
        return if (visible.size == chapters.size) this else copy(chapters = visible, filtered = true)
    }
}

suspend fun <T : Any> readSeriesContents(
    maxPages: Int,
    maxChapters: Int = Int.MAX_VALUE,
    keyOf: (T) -> Any?,
    fetch: suspend (String?) -> SeriesChapterPage<T>,
): SeriesContents<T> {
    require(maxPages > 0 && maxChapters > 0)
    val visited = mutableSetOf<String>()
    val entries = linkedMapOf<Any, T>()
    var cursor: String? = null
    var expected = 0
    var watched: Boolean? = null
    repeat(maxPages) {
        currentCoroutineContext().ensureActive()
        val page = fetch(cursor)
        currentCoroutineContext().ensureActive()
        if (watched == null) watched = page.watched
        if (page.expected > 0) {
            if (expected > 0 && page.expected != expected) throw SeriesChapterPaginationException("系列分册数发生变化")
            expected = page.expected
        }
        for (entry in page.items) {
            val key = keyOf(entry) ?: throw SeriesChapterPaginationException("分册不属于当前系列")
            if (key !in entries) entries[key] = entry
            if (entries.size > maxChapters) throw SeriesChapterPaginationException("系列分册超过上限")
        }
        val next = page.nextUrl?.takeIf(String::isNotBlank)
        if (next == null) {
            if (expected > 0 && entries.size != expected) throw SeriesChapterPaginationException("系列目录缺少分册")
            return SeriesContents(entries.values.toList(), filtered = false, watched)
        }
        if (!visited.add(next)) throw SeriesChapterPaginationException("系列分页游标重复")
        cursor = next
    }
    throw SeriesChapterPaginationException("系列超过分页上限")
}
