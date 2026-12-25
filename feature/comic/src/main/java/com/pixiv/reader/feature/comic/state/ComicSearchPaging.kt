package com.pixiv.reader.feature.comic.state

import com.pixiv.api.Pageable
import com.pixiv.reader.core.ui.state.PagedState

internal suspend fun <T : Any> PagedState<T>.loadComicSearch(
    keyword: String,
    fetch: suspend (String, Int) -> List<T?>,
) {
    suspend fun page(cursor: String?): Pageable<T> {
        val result = comicResultPage(keyword, cursor, fetch)
        return object : Pageable<T> {
            override val items = result.items
            override val nextPageUrl = result.next
        }
    }
    reset()
    loadInitial(fetch = { page(null) }, fetchNext = ::page)
}
