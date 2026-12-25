package com.pixiv.reader.core.detail.state

import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesResp
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.novel.SeriesContents
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.core.network.novel.visibleChapters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class NovelDirectory(
    scope: CoroutineScope,
    filters: Flow<FeedFilter>,
    private val fetch: suspend (Long) -> List<Novel>,
) {
    val rules = filters.map { it.withoutNovelLanguage() }.stateIn(scope, SharingStarted.Eagerly, null)
    private var generation = 0L
    private var seriesId: Long? = null
    private var complete: List<Novel>? = null

    fun reset(id: Long?) {
        generation++
        seriesId = id
        complete = null
    }

    // 分页组件在重复游标时也会停止，不能拿 hasMore 推断目录完整。首屏已经过归属校验和去重。
    fun rememberFirstPage(id: Long, page: NovelSeriesResp) {
        if (id != seriesId || !page.next_url.isNullOrBlank()) return
        val expected = page.novel_series_detail?.content_count ?: 0
        if (expected <= 0 || page.items.size == expected) complete = page.items
    }

    // 选章不改变系列入口的下载主键。展示与点击之间若已切换过滤条件，失效选区不能继续入队。
    fun anchorFor(selected: SeriesSelection<Novel>): Novel? {
        val filter = rules.value ?: return null
        val visible = complete?.visibleChapters(filter) ?: return null
        val ids = if (selected.whole) null else selected.chapters.map(Novel::id)
        if (visible.select(ids, Novel::id) != selected) return null
        return visible.chapters.firstOrNull()
    }

    suspend fun load(): SeriesContents<Novel> {
        val id = requireNotNull(seriesId)
        val version = generation
        val chapters = complete ?: fetch(id)
        val filter = rules.filterNotNull().first()
        currentCoroutineContext().ensureActive()
        if (generation != version) throw CancellationException("Series changed")
        complete = chapters
        return chapters.visibleChapters(filter)
    }
}
