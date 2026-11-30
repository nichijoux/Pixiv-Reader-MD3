package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.network.paging.PagedState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun <T> PagedState<T>.loadMoreWhenSearchIsEmpty() {
    repeat(3) {
        currentCoroutineContext().ensureActive()
        if (items.value.isNotEmpty() || !hasMore.value || error.value != null) return
        loadMore()
    }
}
