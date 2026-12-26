package com.pixiv.reader.feature.comic.state

import com.pixiv.reader.core.common.model.ComicTile
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.network.comic.ComicSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

suspend fun <T : Any> PageController<T>.loadComicSearch(
    keyword: String,
    fetch: suspend (String, Int) -> List<T?>,
) {
    suspend fun page(cursor: String?): PageBatch<T> {
        val result = comicResultPage(keyword, cursor, fetch)
        return PageBatch(result.items, result.next)
    }
    reset()
    first(fetch = { page(null) }, fetchNext = ::page)
}

class ComicSearch(
    private val scope: CoroutineScope,
    private val site: ComicSource,
    private val failed: (Throwable) -> Unit = {},
) {
    private val pages = PageController<ComicTile>(accepts = { it.id > 0L }, keyOf = ComicTile::id)
    val state = pages.state
    private val term = MutableStateFlow("")
    val query = term.asStateFlow()
    private var task: Job? = null

    fun search(input: String) {
        val next = comicSearchTerm(input, query.value, state.value.busy) ?: return
        task?.cancel()
        term.value = next
        task = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            pages.loadComicSearch(next, site::find)
            state.value.failure?.let(failed)
        }
    }

    fun retry() {
        if (state.value.hasPage && state.value.cursor != null) more() else search(query.value)
    }

    fun more() {
        if (state.value.busy || state.value.cursor == null) return
        task = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            pages.more()
            state.value.failure?.let(failed)
        }
    }
}
