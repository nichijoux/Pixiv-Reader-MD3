package com.pixiv.reader.feature.comic.state

import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.SiteSection
import com.pixiv.reader.core.common.mapContent
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.network.comic.ComicSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class ComicWorkController(
    scope: CoroutineScope,
    private val site: ComicSource,
    private val id: Long,
    ascending: Boolean = true,
) {
    val work = SiteSection<ComicDetails>(scope)
    private val directory = SiteSection<List<ComicChapterEntry>>(scope)
    private val order = MutableStateFlow(ascending)
    val chapters = combine(order, directory.result) { forward, result ->
        ComicChaptersPage(forward, result.mapContent { if (forward) it else it.asReversed() })
    }.stateIn(scope, SharingStarted.Eagerly, ComicChaptersPage(ascending))

    fun start() {
        loadWork()
        loadChapters()
    }

    private fun loadWork() = work.load {
        require(id > 0L)
        site.work(id).also { require(it.id == id) }
    }

    private fun loadChapters() = directory.load {
        // 一直使用站点正序，倒序仅翻转展示。重复 ID 的可读性有冲突时保留更严格的限制。
        require(id > 0L)
        val entries = linkedMapOf<Any, ComicChapterEntry>()
        for (row in site.chapters(id, ascending = true)) {
            val chapter = row.episode ?: continue
            val key: Any = chapter.id.takeIf { it > 0L } ?: row
            val previous = entries[key]
            if (previous == null || previous.readable && !row.readable) entries[key] = row
        }
        entries.values.toList()
    }

    fun toggleOrder() {
        if (directory.result.value == LoadState.Loading) return
        order.value = !order.value
        if (directory.result.value is LoadState.Error) loadChapters()
    }

    fun retry() {
        if (work.result.value is LoadState.Error) loadWork()
        if (directory.result.value is LoadState.Error) loadChapters()
    }
}
