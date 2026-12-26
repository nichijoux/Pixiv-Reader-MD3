package com.pixiv.reader.feature.discover.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.component.layout.WorkDetailState
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.SavedSearch
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.TabLoadPhase

@Composable
internal fun ColumnScope.SearchResultPager(
    viewModel: DiscoverViewModel,
    submittedSearch: SavedSearch?,
    detail: WorkDetailState,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
) {
    val session = viewModel.session
    val searchType by session.type.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()
    val isSavedSearch = submittedSearch != null && submittedSearch in savedSearches
    val illustStatus by session.status(SearchType.ILLUST).collectAsStateWithLifecycle()
    val novelStatus by session.status(SearchType.NOVEL).collectAsStateWithLifecycle()
    val searchIllustItems by viewModel.illustPaged.items.collectAsStateWithLifecycle()
    val searchNovelItems by viewModel.novelPaged.items.collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val visibleIds = remember(searchType, illustStatus, novelStatus, searchIllustItems, searchNovelItems, contentFilter) {
        when {
            searchType == SearchType.ILLUST && illustStatus.phase == TabLoadPhase.READY ->
                searchIllustItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
            searchType == SearchType.NOVEL && novelStatus.phase == TabLoadPhase.READY ->
                searchNovelItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
            else -> emptySet()
        }
    }
    val saving by viewModel.batchSaving.collectAsStateWithLifecycle()
    LaunchedEffect(detail.selected, visibleIds, searchType) { detail.closeIfMissing(visibleIds) }
    SearchResultsPager(
        session, options, isSavedSearch, viewModel::setSearchSaved,
        hasVisible = visibleIds.isNotEmpty(), closeDetail = detail::close,
        selectionBar = { type, selection ->
            val active = selection.keys.intersect(visibleIds)
            SelectionBatchBar(
                selectedCount = active.size,
                allSelected = visibleIds.isNotEmpty() && active.size == visibleIds.size,
                onToggleSelectAll = { if (!saving) selection.toggleAll(visibleIds) },
                onAddBookmarks = {
                    viewModel.batchBookmarkSelected(type, active) { remaining ->
                        if (session.selection.value === selection) {
                            if (remaining.isEmpty()) session.exitSelection() else selection.keys = remaining
                        }
                    }
                },
                onDownload = if (type != SearchType.ILLUST) null else ({
                    viewModel.downloadSelectedIllusts(active)
                    session.exitSelection()
                }),
                onExit = session::exitSelection,
            )
        },
    ) { pageType, _, selection ->
        val toggleSelect: (Long) -> Unit = { if (!saving) selection?.toggle(it) }
        val pageSelecting = selection != null
        val selectedIds = selection?.keys.orEmpty()
        when (pageType) {
            SearchType.ILLUST -> IllustSearchResults(
                viewModel = viewModel,
                onOpenIllust = onOpenIllust,
                onOpenUser = onOpenUser,
                selectionMode = pageSelecting,
                selectedIds = selectedIds,
                onToggleSelect = toggleSelect,
            )

            SearchType.NOVEL -> NovelSearchResults(
                viewModel = viewModel,
                onOpenNovel = onOpenNovel,
                onOpenUser = onOpenUser,
                onOpenSeries = onOpenSeries,
                selectionMode = pageSelecting,
                selectedIds = selectedIds,
                onToggleSelect = toggleSelect,
            )

            SearchType.USER -> UserSearchResults(viewModel, onOpenUser)
        }
    }
}
