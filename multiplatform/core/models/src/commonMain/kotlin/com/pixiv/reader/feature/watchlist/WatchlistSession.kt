package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class WatchlistSegment(val routeValue: String) {
    NOVEL("novel"),
    MANGA("manga");

    companion object {
        fun parse(raw: String?): WatchlistSegment =
            if (raw == MANGA.routeValue) MANGA else NOVEL
    }
}

suspend fun <T> PageController<T>.reloadWatchlist(
    fetch: suspend () -> PageBatch<T>,
    fetchNext: suspend (String) -> PageBatch<T>,
) {
    reset()
    first(fetch, fetchNext)
}

/** 小说、漫画各持有一个原始窗口。撤销只还原可见性，强制刷新才废弃对应的旧游标和撤销记录。 */
class WatchlistSession(
    private val scope: CoroutineScope,
    initial: WatchlistSegment,
    private val fetch: suspend (novel: Boolean, cursor: String?) -> PageBatch<Work>,
    val overrides: (novel: Boolean) -> StateFlow<Map<Long, ToggleUiState>>,
    private val resetUndo: (novel: Boolean) -> Unit,
    private val accepts: (Work) -> Boolean = { true },
) {
    private val selected = MutableStateFlow(initial)
    val segment = selected.asStateFlow()
    private val pages = mutableMapOf<WatchlistSegment, PageController<Work>>()

    private fun page(type: WatchlistSegment) = pages.getOrPut(type) {
        PageController(keyOf = Work::id, accepts = accepts)
    }

    fun state(type: WatchlistSegment) = page(type).state

    fun select(type: WatchlistSegment, refresh: Boolean = false) {
        selected.value = type
        val controller = page(type)
        if (!refresh && !controller.needsInitialLoad()) return
        val novel = type == WatchlistSegment.NOVEL
        if (refresh) resetUndo(novel)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            controller.reloadWatchlist({ fetch(novel, null) }, { fetch(novel, it) })
        }
    }

    fun more(type: WatchlistSegment) {
        if (selected.value == type) scope.launch(start = CoroutineStart.UNDISPATCHED) { page(type).more() }
    }

    fun canRemove(row: Work): Boolean {
        if (row.id <= 0 || row.muted || row.novelSeries != (selected.value == WatchlistSegment.NOVEL)) return false
        val state = overrides(row.novelSeries).value[row.id]
        return state == null || state == ToggleUiState.ON
    }
}
