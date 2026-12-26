package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.common.model.FeedRequests
import com.pixiv.reader.core.common.model.SeriesDetailInfo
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
    private val enrich: suspend (List<Long>, MutableStateFlow<Map<Long, SeriesDetailInfo>>, Boolean, Boolean) -> Unit,
    private val createPage: () -> PageController<Work> = { PageController(keyOf = Work::id) },
    private val failed: suspend (Throwable) -> Unit = {},
    private val showRefreshError: Boolean = false,
) {
    private val selected = MutableStateFlow(initial)
    val segment = selected.asStateFlow()
    private val pages = mutableMapOf<WatchlistSegment, PageController<Work>>()

    private val summaries = mutableMapOf<WatchlistSegment, MutableStateFlow<Map<Long, SeriesDetailInfo>>>()
    private val pulls = FeedRequests<WatchlistSegment>()
    val refreshing = pulls.refreshing

    private fun page(type: WatchlistSegment) = pages.getOrPut(type, createPage)
    private fun details(type: WatchlistSegment) = summaries.getOrPut(type) { MutableStateFlow(emptyMap()) }
    fun info(type: WatchlistSegment): StateFlow<Map<Long, SeriesDetailInfo>> = details(type)

    private fun fill(type: WatchlistSegment, refresh: Boolean = false) {
        val ids = state(type).value.items.filterNot(Work::muted).map(Work::id)
        if (ids.isNotEmpty()) scope.launch {
            enrich(ids, details(type), type == WatchlistSegment.NOVEL, refresh)
        }
    }

    // 首页下拉保留旧行，独立追更页的强制重试仍会废弃所有旧请求。
    fun loadNovels(refresh: Boolean = false) {
        val type = WatchlistSegment.NOVEL
        val controller = page(type)
        if (refresh && controller.needsInitialLoad(refresh = true)) resetUndo(true)
        if (!refresh && !controller.needsInitialLoad() && details(type).value.isEmpty()) fill(type)
        pulls.submit(
            scope, type, controller, refresh, fetch = { fetch(true, it) },
            showRefreshError = showRefreshError, onFailure = failed, onSuccess = { fill(type, it) },
        )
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
            if (controller.state.value.failure == null) fill(type)
        }
    }

    fun more(type: WatchlistSegment) {
        if (selected.value == type) scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val controller = page(type)
            val previous = controller.state.value.items
            controller.more()
            if (previous !== controller.state.value.items) fill(type)
        }
    }

    fun canRemove(row: Work): Boolean {
        if (row.id <= 0 || row.muted || row.novelSeries != (selected.value == WatchlistSegment.NOVEL)) return false
        val state = overrides(row.novelSeries).value[row.id]
        return state == null || state == ToggleUiState.ON
    }
}
