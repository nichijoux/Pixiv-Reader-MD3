package com.pixiv.reader.feature.discover.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.toCardData
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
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
    val searchType by viewModel.type.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(
        initialPage = searchType.ordinal,
        pageCount = { SearchType.entries.size },
    )
    val scope = rememberCoroutineScope()
    val isPopularPreview by viewModel.isPopularPreview.collectAsStateWithLifecycle()
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val submittedSearch by viewModel.submittedSearch.collectAsStateWithLifecycle()
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()
    val isSavedSearch = submittedSearch != null && submittedSearch in savedSearches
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        PillSegmentedRow(
                            options = SEARCH_TYPE_OPTIONS,
                            selected = currentTab ?: SearchType.ILLUST,
                            onSelect = { target ->
                                scope.launch { pagerState.animateScrollToPage(target.ordinal) }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                        ) {
                            AnimatedVisibility(
                                visible = supportsSelection,
                                enter = fadeIn() + expandHorizontally(),
                                exit = fadeOut() + shrinkHorizontally(),
                            ) {
                                SearchHeaderIconButton(
                                    icon = Icons.Filled.Checklist,
                                    contentDescription = stringResource(CoreUiR.string.select_mode_cd),
                                    active = selectionMode,
                                    enabled = visibleIds.isNotEmpty(),
                                    onClick = {
                                        if (selectionMode) exitSelection() else selectionMode = true
                                    },
                                )
                            }
                            SearchHeaderIconButton(
                                icon = if (isSavedSearch) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = stringResource(
                                    if (isSavedSearch) R.string.search_remove_saved else R.string.search_save,
                                ),
                                active = isSavedSearch,
                                enabled = submittedSearch != null,
                                onClick = {
                                    submittedSearch?.let { viewModel.setSearchSaved(it, !isSavedSearch) }
                                },
                            )
                        }
                    }
                }
            }
            if (!isSelecting) {
                ActiveFilterChipsRow(viewModel = viewModel)
            }
            AnimatedVisibility(
                visible = !isSelecting && isPopularPreview && !isPremium && currentTab != SearchType.USER,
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

private val SEARCH_TYPE_OPTIONS = SearchType.entries.map { it to it.labelRes }

@Composable
private fun SearchHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    accent: Color = SettingAccentBlue,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val colorScheme = MaterialTheme.colorScheme
    val dark = colorScheme.surface.luminance() < 0.5f
    val resolvedAccent = resolveAccent(accent)
    val baseContainer = if (dark) colorScheme.surfaceContainerLow else colorScheme.surfaceContainerHigh
    val containerColor = if (active) {
        resolvedAccent.copy(alpha = if (dark) 0.22f else 0.14f)
    } else {
        baseContainer
    }
    val contentColor = when {
        !enabled -> colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        active -> resolvedAccent
        else -> colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        shape = AppShapes.circle,
        color = containerColor,
        modifier = Modifier
            .size(Sizes.s40)
            .semantics {
                this.role = Role.Button
                this.selected = active
                this.contentDescription = contentDescription
            }
            .pressScale(interaction),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(Sizes.s20),
            )
        }
    }
}

@Composable
private fun PopularPreviewStrip(
    onSwitchToLatest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHapticCue()
    val colorScheme = MaterialTheme.colorScheme
    val dark = colorScheme.surface.luminance() < 0.5f
    val accent = resolveAccent(SettingAccentOrange)
    val actionInteraction = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        shape = AppShapes.card,
        color = accent.copy(alpha = if (dark) 0.14f else 0.08f),
        border = BorderStroke(0.5.dp, accent.copy(alpha = if (dark) 0.32f else 0.22f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.md,
                    end = Spacing.xsPlus,
                    top = Spacing.xsPlus,
                    bottom = Spacing.xsPlus,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = Icons.Filled.Whatshot,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(Sizes.s16),
            )
            Text(
                text = stringResource(R.string.search_popular_preview_banner),
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onSwitchToLatest()
                },
                interactionSource = actionInteraction,
                shape = AppShapes.pill,
                color = accent.copy(alpha = if (dark) 0.22f else 0.14f),
                modifier = Modifier.pressScale(actionInteraction),
            ) {
                Text(
                    text = stringResource(R.string.search_switch_latest),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xsPlus),
                )
            }
        }
    }
}
