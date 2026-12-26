package com.pixiv.reader.core.ui.state

import com.pixiv.api.Pageable
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.common.model.selectState

fun <T> Pageable<T>.pageBatch() = PageBatch(items, nextPageUrl)

class PagedState<T>(
    ranked: Boolean = false,
    accepts: ((T) -> Boolean)? = null,
    keySelector: ((T) -> Any?)? = null,
) {
    val controller = PageController(ranked, accepts, keySelector)
    val state = controller.state
    val items = state.selectState { it.items }
    val hasPage = state.selectState { it.hasPage }
    val ranks = state.selectState { it.ranks }
    val isLoading = state.selectState { it.loading }
    val isLoadingMore = state.selectState { it.appending }
    val hasMore = state.selectState { it.hasMore }
    val error = state.selectState { it.error }
    val isStale = state.selectState { it.stale }

    fun needsInitialLoad(refresh: Boolean = false) = controller.needsInitialLoad(refresh)

    suspend fun loadFirstPage(
        refresh: Boolean,
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
    ) {
        if (refresh) reset()
        loadInitial(fetch, fetchNext)
    }

    suspend fun refreshPreserving(
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
        saveSnapshot: (suspend (List<T>, String?) -> Unit)? = null,
    ) = controller.first({ fetch().pageBatch() }, { fetchNext(it).pageBatch() }, preserve = true, saveSnapshot = saveSnapshot)

    suspend fun loadInitial(
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
    ) {
        controller.first({ fetch().pageBatch() }, { fetchNext(it).pageBatch() })
    }

    suspend fun loadMore() = controller.more()
    fun reset() = controller.reset()
    fun removeByKey(key: Any) = controller.removeByKey(key)

    fun restoreSnapshot(
        items: List<T>,
        nextUrl: String?,
        fetchNext: (suspend (String) -> Pageable<T>)? = null,
    ) = controller.restoreSnapshot(PageBatch(items, nextUrl), fetchNext?.let { fetch -> { fetch(it).pageBatch() } })
}
