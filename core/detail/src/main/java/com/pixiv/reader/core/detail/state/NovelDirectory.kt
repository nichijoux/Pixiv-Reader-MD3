package com.pixiv.reader.core.detail.state

import com.pixiv.reader.core.network.novel.acceptsChapter
import com.pixiv.reader.core.network.novel.ChapterDirectory
import com.pixiv.reader.core.network.novel.SeriesChapterPage
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesResp
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.novel.SeriesContents
import com.pixiv.reader.core.network.novel.SeriesSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class NovelDirectory(
    scope: CoroutineScope,
    filters: Flow<FeedFilter>,
    fetch: suspend (Long) -> List<Novel>,
) {
    val rules = filters.map { it.withoutNovelLanguage() }.stateIn(scope, SharingStarted.Eagerly, null)
    val chapters = ChapterDirectory(Novel::id, FeedFilter::acceptsChapter) { id ->
        SeriesContents(fetch(id), filtered = false)
    }

    fun reset(id: Long?) = chapters.reset(id)

    fun rememberFirstPage(id: Long, page: NovelSeriesResp) {
        chapters.rememberFirstPage(id, SeriesChapterPage(
            page.items, page.next_url, page.novel_series_detail?.content_count ?: 0,
        ))
    }

    fun anchorFor(selected: SeriesSelection<Novel>): Novel? =
        rules.value?.let { chapters.anchorFor(selected, it) }

    suspend fun load() = chapters.load { rules.filterNotNull().first() }
}
