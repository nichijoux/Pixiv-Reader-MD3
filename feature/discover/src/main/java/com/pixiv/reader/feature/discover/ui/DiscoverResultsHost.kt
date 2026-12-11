package com.pixiv.reader.feature.discover.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.toCardData
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.SearchType
import kotlinx.coroutines.launch

@Composable
internal fun SearchResultPager(
    viewModel: DiscoverViewModel,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
) {
    // 初始页跟随 VM 当前类型，否则深链 setType(NOVEL) 后首组合 page=0 会同步回插画并重复搜索
    val pagerState = rememberPagerState(
        initialPage = viewModel.type.value.ordinal,
        pageCount = { SearchType.entries.size },
    )
    val scope = rememberCoroutineScope()
    val isPopularPreview by viewModel.isPopularPreview.collectAsStateWithLifecycle()
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val submittedSearch by viewModel.submittedSearch.collectAsStateWithLifecycle()
    val searchIllustItems by viewModel.illustPaged.items.collectAsStateWithLifecycle()
    val popularIllustItems by viewModel.popularIllusts.collectAsStateWithLifecycle()
    val searchNovelItems by viewModel.novelPaged.items.collectAsStateWithLifecycle()
    val popularNovelItems by viewModel.popularNovels.collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val currentTab = SearchType.entries.getOrNull(pagerState.currentPage)
    val visibleIllustIds = remember(isPopularPreview, searchIllustItems, popularIllustItems, contentFilter) {
        val raw = if (isPopularPreview) popularIllustItems else searchIllustItems
        raw.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
    }
    val visibleNovelIds = remember(isPopularPreview, searchNovelItems, popularNovelItems, contentFilter) {
        val raw = if (isPopularPreview) popularNovelItems else searchNovelItems
        raw.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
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

    LaunchedEffect(pagerState.currentPage, submittedSearch, isPopularPreview) {
        if (selectionMode) exitSelection()
    }
    BackHandler(enabled = selectionMode, onBack = ::exitSelection)

    LaunchedEffect(pagerState.settledPage) {
        val page = pagerState.settledPage
        if (page in SearchType.entries.indices) {
            viewModel.setType(SearchType.entries[page])
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(
            modifier = Modifier.heroReturnChrome(),
            selectedTabIndex = pagerState.currentPage.coerceIn(0, SearchType.entries.size - 1),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            SearchType.entries.forEachIndexed { index, t ->
                Tab(
                    selected = pagerState.currentPage == index,
                    onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                    text = { Text(stringResource(t.labelRes)) },
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heroReturnChrome()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            AnimatedContent(
                targetState = isSelecting,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "searchSelectionBar",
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
                    SearchActionRow(
                        viewModel = viewModel,
                        showSelectToggle = supportsSelection && visibleIds.isNotEmpty(),
                        selectionMode = selectionMode,
                        onToggleSelectionMode = {
                            if (selectionMode) exitSelection() else selectionMode = true
                        },
                    )
                }
            }
        }
        if (!isSelecting && isPopularPreview && !isPremium && currentTab != SearchType.USER) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                shape = AppShapes.card,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.md, end = Spacing.xs, top = Spacing.xxs, bottom = Spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        text = stringResource(R.string.search_popular_preview_banner),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::switchToLatestSort) {
                        Text(stringResource(R.string.search_switch_latest))
                    }
                }
            }
        }
        val toggleSelect: (Long) -> Unit = { id ->
            selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
        }
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isSelecting,
        ) { page ->
            val pageType = SearchType.entries.getOrNull(page)
            val pageSelecting = isSelecting && pageType == currentTab
            when (pageType) {
                SearchType.ILLUST -> if (isPopularPreview) {
                    HotIllustGrid(
                        viewModel = viewModel,
                        onOpenIllust = onOpenIllust,
                        onOpenUser = onOpenUser,
                        selectionMode = pageSelecting,
                        selectedIds = selectedIds,
                        onToggleSelect = toggleSelect,
                    )
                } else {
                    IllustSearchResults(
                        viewModel = viewModel,
                        onOpenIllust = onOpenIllust,
                        onOpenUser = onOpenUser,
                        selectionMode = pageSelecting,
                        selectedIds = selectedIds,
                        onToggleSelect = toggleSelect,
                    )
                }

                SearchType.NOVEL -> if (isPopularPreview) {
                    HotNovelList(
                        viewModel = viewModel,
                        onOpenNovel = onOpenNovel,
                        onOpenUser = onOpenUser,
                        onOpenSeries = onOpenSeries,
                        selectionMode = pageSelecting,
                        selectedIds = selectedIds,
                        onToggleSelect = toggleSelect,
                    )
                } else {
                    NovelSearchResults(
                        viewModel = viewModel,
                        onOpenNovel = onOpenNovel,
                        onOpenUser = onOpenUser,
                        onOpenSeries = onOpenSeries,
                        selectionMode = pageSelecting,
                        selectedIds = selectedIds,
                        onToggleSelect = toggleSelect,
                    )
                }

                SearchType.USER -> UserSearchResults(viewModel, onOpenUser)
                null -> {}
            }
        }
    }
}

@Composable
private fun HotIllustGrid(
    viewModel: DiscoverViewModel,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
) {
    val popular by viewModel.popularIllusts.collectAsStateWithLifecycle()
    val loading by viewModel.popularIllustsLoading.collectAsStateWithLifecycle()
    val error by viewModel.popularIllustsError.collectAsStateWithLifecycle()
    if (loading && popular.isEmpty()) {
        IllustWaterfallSkeleton()
        return
    }
    if (error != null && popular.isEmpty()) {
        ErrorBox(message = error, onRetry = viewModel::retry)
        return
    }
    if (popular.isEmpty()) {
        EmptyBox(stringResource(R.string.search_no_hot))
        return
    }
    IllustWaterfallGrid(
        illusts = popular,
        onItemClick = onOpenIllust,
        onLoadMore = {},
        hasMore = false,
        isLoadingMore = false,
        onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
        onTagClick = { tag ->
            viewModel.onQueryChange(tag)
            viewModel.search()
        },
        onOpenUser = onOpenUser,
        selectionMode = selectionMode,
        selectedIds = selectedIds,
        onToggleSelect = onToggleSelect,
    )
}

@Composable
private fun HotNovelList(
    viewModel: DiscoverViewModel,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
) {
    val popular by viewModel.popularNovels.collectAsStateWithLifecycle()
    val loading by viewModel.popularNovelsLoading.collectAsStateWithLifecycle()
    val error by viewModel.popularNovelsError.collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val visible = remember(popular, contentFilter) {
        if (contentFilter.isActive) popular.filter { contentFilter.accepts(it) } else popular
    }
    if (loading && popular.isEmpty()) {
        NovelSearchSkeleton()
        return
    }
    if (error != null && popular.isEmpty()) {
        ErrorBox(message = error, onRetry = viewModel::retry)
        return
    }
    if (popular.isEmpty()) {
        EmptyBox(stringResource(R.string.search_no_hot))
        return
    }
    if (visible.isEmpty() && contentFilter.isActive) {
        EmptyBox(
            text = stringResource(com.pixiv.reader.core.ui.R.string.content_filtered_empty),
            hint = stringResource(com.pixiv.reader.core.ui.R.string.content_filtered_count_hint, popular.size),
        )
        return
    }
    // item lambda 非组合上下文，需在外部提前读取 motionScheme
    val motionScheme = MaterialTheme.motionScheme
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.xs,
            bottom = Spacing.xl + LocalNavBarBottomPadding.current +
                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(visible, key = { it.id }) { novel ->
            NovelCard(
                novel = novel.toCardData(),
                onClick = { onOpenNovel(novel.id) },
                onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                onToggleFavorite = { fav -> viewModel.toggleNovelFavorite(novel.id, fav) },
                onTagClick = { tag ->
                    viewModel.onQueryChange(tag)
                    viewModel.search()
                },
                onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
                modifier = Modifier.animateItem(
                    fadeInSpec = motionScheme.fastEffectsSpec<Float>(),
                    placementSpec = motionScheme.fastSpatialSpec<IntOffset>(),
                ),
                selectionMode = selectionMode,
                selected = novel.id in selectedIds,
                onToggleSelect = onToggleSelect?.let { toggle -> { toggle(novel.id) } },
            )
        }
    }
}
