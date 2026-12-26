package com.pixiv.reader.core.ranking.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.common.model.RankingSession
import com.pixiv.reader.core.ranking.state.RankingModeInfo
import kotlinx.coroutines.flow.StateFlow

@Composable
fun <T> RankingList(
    modes: List<RankingModeInfo>,
    session: RankingSession<T, *>,
    emptyText: String,
    modifier: Modifier = Modifier,
    filter: ((T) -> Boolean)? = null,
    filterKey: Any? = null,
    hasContentFilter: Boolean = false,
    filteredEmptyText: String? = null,
    skeleton: @Composable () -> Unit = {},
    gridMinColumnWidth: Dp? = null,
    listHeader: (@Composable () -> Unit)? = null,
    onSelected: (String) -> Unit = {},
    errorText: String? = null,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
    itemContent: @Composable (T, Int) -> Unit,
) {
    val date by session.selectedDate.collectAsState()
    RankingPager(
        modes = modes, initialPage = modes.indexOfFirst { it.value == session.currentMode }.coerceAtLeast(0),
        onModeSelect = { session.select(it); onSelected(it) }, modifier = modifier,
        stateKey = date.orEmpty(), listHeader = listHeader,
    ) { mode, activated ->
        val controller = session.pageFor(mode.value)
        val page = key(controller) { observe(controller.state) }
        RankingContent(
            mode = mode, isActivated = activated, items = page.items,
            isLoading = page.loading || !page.hasPage && page.failure == null,
            isLoadingMore = page.appending, hasMore = page.cursor != null,
            error = page.error?.let { errorText ?: it },
            onRetry = session::retry, onLoadMore = session::more,
            emptyText = emptyText, hasContentFilter = hasContentFilter, filter = filter,
            filterKey = session.query(mode.value) to filterKey,
            filteredEmptyText = filteredEmptyText, gridMinColumnWidth = gridMinColumnWidth,
            skeleton = skeleton,
        ) { item, position -> itemContent(item, page.ranks.getOrNull(position - 1) ?: position) }
    }
}
