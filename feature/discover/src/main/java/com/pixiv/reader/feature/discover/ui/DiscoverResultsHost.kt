package com.pixiv.reader.feature.discover.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.component.layout.WorkDetailState
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.SavedSearch
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.TabLoadPhase
import kotlinx.coroutines.launch

@Composable
internal fun SearchResultPager(
    viewModel: DiscoverViewModel,
    submittedSearch: SavedSearch?,
    detail: WorkDetailState,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
) {
    // 初始页跟随 VM 当前类型，否则深链指定小说后首组合 page=0 会反向同步回插画
    val searchType by viewModel.type.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(
        initialPage = searchType.ordinal,
        pageCount = { SearchType.entries.size },
    )
    val scope = rememberCoroutineScope()
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()
    val isSavedSearch = submittedSearch != null && submittedSearch in savedSearches
    val illustStatus by viewModel.illustStatus.collectAsStateWithLifecycle()
    val novelStatus by viewModel.novelStatus.collectAsStateWithLifecycle()
    val searchIllustItems by viewModel.illustPaged.items.collectAsStateWithLifecycle()
    val searchNovelItems by viewModel.novelPaged.items.collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val currentTab = SearchType.entries.getOrNull(pagerState.currentPage)
    val currentTabStatus = when (currentTab) {
        SearchType.ILLUST -> illustStatus
        SearchType.NOVEL -> novelStatus
        else -> null
    }
    val isCurrentPopularPreview = currentTabStatus?.isPopularPreview == true
    val visibleIllustIds = remember(illustStatus.phase, searchIllustItems, contentFilter) {
        if (illustStatus.phase != TabLoadPhase.READY) {
            emptySet()
        } else {
            searchIllustItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
        }
    }
    val visibleNovelIds = remember(novelStatus.phase, searchNovelItems, contentFilter) {
        if (novelStatus.phase != TabLoadPhase.READY) {
            emptySet()
        } else {
            searchNovelItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
        }
    }
    val visibleIds = when (currentTab) {
        SearchType.ILLUST -> visibleIllustIds
        SearchType.NOVEL -> visibleNovelIds
        else -> emptySet()
    }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }
    val supportsSelection = currentTab == SearchType.ILLUST || currentTab == SearchType.NOVEL
    val isSelecting = selectionMode && supportsSelection

    LaunchedEffect(detail.selected, visibleIds, currentTab, searchType) {
        // 滑动预览相邻页后取消时，原页的选择仍有效。
        if (currentTab == searchType) detail.closeIfMissing(visibleIds)
    }
    LaunchedEffect(pagerState.currentPage, submittedSearch, isCurrentPopularPreview) {
        if (selectionMode) exitSelection()
    }
    BackHandler(enabled = selectionMode, onBack = ::exitSelection)

    // 仅在外部（如深链、常用搜索）切换 VM 类型时同步 Pager，避免与手动滑动抢占
    LaunchedEffect(searchType) {
        if (pagerState.currentPage != searchType.ordinal) {
            pagerState.scrollToPage(searchType.ordinal)
        }
    }

    // 滑动跨过中点时预载目标页（不改正式选中态，松手取消不影响原页面业务状态）
    LaunchedEffect(pagerState.targetPage) {
        val page = pagerState.targetPage
        if (page in SearchType.entries.indices) {
            viewModel.prefetchTab(SearchType.entries[page])
        }
    }

    // 页面稳定落位后正式提交选中类型与头部收藏快照
    LaunchedEffect(pagerState.settledPage) {
        val page = pagerState.settledPage
        if (page in SearchType.entries.indices) {
            viewModel.setType(SearchType.entries[page])
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heroReturnChrome()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            AnimatedContent(
                targetState = isSelecting,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "searchHeaderMode",
            ) { selecting ->
                if (selecting && currentTab != null) {
                    val activeSelected = selectedIds.intersect(visibleIds)
                    val allSelected = visibleIds.isNotEmpty() && activeSelected.size == visibleIds.size
                    SelectionBatchBar(
                        selectedCount = activeSelected.size,
                        allSelected = allSelected,
                        onToggleSelectAll = {
                            selectedIds = if (allSelected) emptySet() else visibleIds
                        },
                        onAddBookmarks = {
                            viewModel.batchBookmarkSelected(currentTab, activeSelected)
                            exitSelection()
                        },
                        onDownload = if (currentTab == SearchType.ILLUST) {
                            {
                                viewModel.downloadSelectedIllusts(activeSelected)
                                exitSelection()
                            }
                        } else {
                            null
                        },
                        onExit = ::exitSelection,
                    )
                } else {
                    SearchResultHeader(
                        currentTab = currentTab,
                        onTab = { target ->
                            viewModel.prefetchTab(target)
                            scope.launch { pagerState.animateScrollToPage(target.ordinal) }
                        },
                        supportsSelection = supportsSelection,
                        selectionMode = selectionMode,
                        hasVisible = visibleIds.isNotEmpty(),
                        onSelect = {
                            detail.close()
                            selectionMode = true
                        },
                        isSavedSearch = isSavedSearch,
                        canSave = submittedSearch != null,
                        onSave = { submittedSearch?.let { viewModel.setSearchSaved(it, !isSavedSearch) } },
                    )
                }
            }
            if (!isSelecting) {
                ActiveFilterChipsRow(viewModel = viewModel)
            }
            AnimatedVisibility(
                visible = !isSelecting && isCurrentPopularPreview && !isPremium && currentTab != SearchType.USER,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                PopularPreviewStrip(onSwitchToLatest = viewModel::switchToLatestSort)
            }
        }
        val toggleSelect: (Long) -> Unit = { id ->
            selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
        }
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isSelecting,
            modifier = Modifier.weight(1f),
        ) { page ->
            val pageType = SearchType.entries.getOrNull(page)
            val pageSelecting = isSelecting && pageType == currentTab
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
                null -> {}
            }
        }
    }
}
