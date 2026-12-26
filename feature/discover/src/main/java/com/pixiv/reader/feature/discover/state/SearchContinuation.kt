package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.MAX_FILTERED_PAGE_FILLS
import com.pixiv.reader.core.ui.state.PagedState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun <T> PagedState<T>.loadMoreWhenSearchIsEmpty() {
    repeat(MAX_FILTERED_PAGE_FILLS) {
        currentCoroutineContext().ensureActive()
        if (items.value.isNotEmpty() || !hasMore.value || error.value != null) return
        loadMore()
    }
}

internal fun <T> PagedState<T>.searchPage(plan: SearchPlan, fetch: suspend (String?) -> PageBatch<T>) =
    SearchPage(controller) {
        controller.first({ fetch(null) }, { fetch(it) })
        if (plan.mode == SearchMode.PAGED) loadMoreWhenSearchIsEmpty()
    }
