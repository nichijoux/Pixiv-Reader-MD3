package com.pixiv.reader.feature.comic.state

import com.pixiv.api.Pageable
import com.pixiv.api.model.ComicWork
import com.pixiv.reader.core.network.paging.PagedState

internal suspend fun PagedState<ComicWork>.loadComicSearch(
    keyword: String,
    fetch: suspend (String, Int) -> List<ComicWork>,
) {
    suspend fun page(number: Int): Pageable<ComicWork> {
        val works = fetch(keyword, number)
        return object : Pageable<ComicWork> {
            override val items = works
            override val nextPageUrl = if (works.size >= 30) "page:${number + 1}" else null
        }
    }
    reset()
    loadInitial(fetch = { page(1) }, fetchNext = { page(it.removePrefix("page:").toInt()) })
}
