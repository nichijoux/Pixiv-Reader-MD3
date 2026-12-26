package com.pixiv.reader.core.network.novel

import com.pixiv.reader.core.common.config.FeedFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 阅读和导出使用同一份原始分册。目录完整性基于服务端计数，不能使用筛选后的分页结果。 */
class ChapterDirectory<T : Any>(
    private val idOf: (T) -> Long,
    private val accepts: (FeedFilter, T) -> Boolean,
    private val fetch: suspend (Long) -> SeriesContents<T>,
) {
    private var generation = 0L
    private var seriesId: Long? = null
    private var complete: SeriesContents<T>? = null

    fun reset(id: Long?) {
        generation++
        seriesId = id
        complete = null
    }

    fun rememberFirstPage(id: Long, page: SeriesChapterPage<T>) {
        if (seriesId != id || !page.nextUrl.isNullOrBlank()) return
        if (page.expected > 0 && page.items.size != page.expected) return
        if (page.items.distinctBy(idOf).size != page.items.size) return
        complete = SeriesContents(page.items, filtered = false, watched = page.watched)
    }

    fun anchorFor(selected: SeriesSelection<T>, filter: FeedFilter): T? {
        val visible = complete?.visible { accepts(filter, it) } ?: return null
        val ids = if (selected.whole) null else selected.chapters.map(idOf)
        if (visible.select(ids, idOf) != selected) return null
        return visible.chapters.firstOrNull()
    }

    suspend fun load(rules: suspend () -> FeedFilter): SeriesContents<T> {
        val id = requireNotNull(seriesId)
        val version = generation
        val chapters = complete ?: fetch(id)
        val filter = rules()
        currentCoroutineContext().ensureActive()
        if (generation != version) throw CancellationException("Series changed")
        complete = chapters
        return chapters.visible { accepts(filter, it) }
    }
}
