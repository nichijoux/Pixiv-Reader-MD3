package com.pixiv.reader.feature.bookmark

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.toCardData
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.PagedFeed
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    // 小说分区标签搜小说类型；空则复用 [onSearchTag]
    onNovelSearchTag: ((String) -> Unit)? = null,
    viewModel: BookmarkViewModel = hiltViewModel(),
) {
    val type by viewModel.type.collectAsStateWithLifecycle()
    val restrict by viewModel.restrict.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val selectedTag by viewModel.selectedTag.collectAsStateWithLifecycle()
    val isBatchOperating by viewModel.isBatchOperating.collectAsStateWithLifecycle()
    val illustItems by viewModel.illustPaged.items.collectAsStateWithLifecycle()
    val novelItems by viewModel.novelPaged.items.collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val visibleIllustIds = remember(illustItems, contentFilter) {
        illustItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
    }
    val visibleNovelIds = remember(novelItems, contentFilter) {
        novelItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
    }
    val visibleIds = when (type) {
        BookmarkType.ILLUST -> visibleIllustIds
        BookmarkType.NOVEL -> visibleNovelIds
    }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var batchRemoveConfirm by remember { mutableStateOf(false) }
    var batchEditOpen by remember { mutableStateOf(false) }
    var batchEditRestrict by remember { mutableStateOf(PixivConstants.RESTRICT_PUBLIC) }
    var batchEditTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var batchExtraTags by remember { mutableStateOf<List<com.pixiv.api.model.BookmarkTag>>(emptyList()) }

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }

    LaunchedEffect(type, restrict, selectedTag) {
        if (selectionMode) exitSelection()
    }
    BackHandler(enabled = selectionMode, onBack = ::exitSelection)

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.bookmark_title),
                onBack = onBack,
                actions = {
                    if (visibleIds.isNotEmpty()) {
                        IconButton(
                            onClick = { if (selectionMode) exitSelection() else selectionMode = true },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Checklist,
                                contentDescription = stringResource(R.string.bookmark_select_mode_cd),
                                tint = if (selectionMode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                val scope = rememberCoroutineScope()
                val pagerState = rememberPagerState(
                    initialPage = BookmarkType.entries.indexOf(type).coerceAtLeast(0),
                    pageCount = { BookmarkType.entries.size },
                )
                LaunchedEffect(pagerState.currentPage) {
                    val page = pagerState.currentPage
                    if (page in BookmarkType.entries.indices) {
                        viewModel.selectType(BookmarkType.entries[page])
                    }
                }
                val isSelecting = selectionMode
                // 正常浏览为「一级分类分段 + 二级筛选条」；进入多选时原地切换为批量操作栏，避免四层顶栏堆叠与误切分页。
                AnimatedContent(
                    targetState = isSelecting,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "bookmarkHeaderMode",
                ) { selecting ->
                    if (selecting) {
                        val activeSelected = selectedIds.intersect(visibleIds)
                        val allSelected = visibleIds.isNotEmpty() && activeSelected.size == visibleIds.size
                        SelectionBatchBar(
                            selectedCount = activeSelected.size,
                            allSelected = allSelected,
                            onToggleSelectAll = {
                                selectedIds = if (allSelected) emptySet() else visibleIds
                            },
                            onDownload = if (type == BookmarkType.ILLUST) {
                                {
                                    viewModel.downloadSelectedIllusts(activeSelected)
                                    exitSelection()
                                }
                            } else {
                                null
                            },
                            onEditBookmarks = {
                                batchEditRestrict = restrict.apiValue
                                batchEditTags = emptyList()
                                batchExtraTags = emptyList()
                                batchEditOpen = true
                            },
                            onRemoveBookmarks = {
                                batchRemoveConfirm = true
                            },
                            onExit = ::exitSelection,
                        )
                    } else {
                        BookmarkFilterHeader(
                            selectedPage = pagerState.currentPage,
                            onSelectPage = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
                            restrict = restrict,
                            onSelectRestrict = viewModel::selectRestrict,
                            tags = tags,
                            selectedTag = selectedTag,
                            onSelectTag = viewModel::selectTag,
                        )
                    }
                }
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !isSelecting,
                    modifier = Modifier.weight(1f),
                ) { page ->
                    val tab = BookmarkType.entries[page]
                    // 重试与触底分别绑定页面类型，预组合的相邻页不触发续页。
                    when (tab) {
                        BookmarkType.ILLUST -> BookmarkIllustList(
                            paged = viewModel.illustPaged,
                            selectedTag = selectedTag,
                            onClearTag = { viewModel.selectTag(null) },
                            onOpenIllust = onOpenIllust,
                            onOpenUser = onOpenUser,
                            onToggleFavorite = viewModel::toggleIllustFavorite,
                            onRetry = { viewModel.retry(tab) },
                            onLoadMore = { viewModel.loadMore(tab) },
                            isCurrentPage = tab == type,
                            selectionMode = selectionMode && tab == type,
                            selectedIds = selectedIds,
                            onToggleSelect = { id ->
                                selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                            },
                        )
                        BookmarkType.NOVEL -> BookmarkNovelList(
                            paged = viewModel.novelPaged,
                            selectedTag = selectedTag,
                            onClearTag = { viewModel.selectTag(null) },
                            onOpenNovel = onOpenNovel,
                            onOpenUser = onOpenUser,
                            onOpenSeries = onOpenSeries,
                            onToggleFavorite = viewModel::toggleNovelFavorite,
                            onTagClick = onNovelSearchTag ?: onSearchTag,
                            onRetry = { viewModel.retry(tab) },
                            onLoadMore = { viewModel.loadMore(tab) },
                            isCurrentPage = tab == type,
                            selectionMode = selectionMode && tab == type,
                            selectedIds = selectedIds,
                            onToggleSelect = { id ->
                                selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                            },
                        )
                    }
                }
            }
        }
    }

    val activeBatchTargets = selectedIds.intersect(visibleIds)
    if (batchRemoveConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.bookmark_batch_remove_title),
            message = stringResource(R.string.bookmark_batch_remove_message, activeBatchTargets.size),
            confirmText = stringResource(R.string.bookmark_batch_remove_confirm),
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                batchRemoveConfirm = false
                viewModel.batchUnbookmark(type, activeBatchTargets, ::exitSelection)
            },
            onDismiss = { batchRemoveConfirm = false },
        )
    }

    BookmarkEditSheet(
        visible = batchEditOpen,
        restrict = batchEditRestrict,
        savedTags = batchEditTags,
        allTags = remember(tags, batchExtraTags) {
            val existing = tags.mapNotNull { it.name }.toSet()
            tags + batchExtraTags.filter { it.name !in existing }
        },
        tagsLoading = false,
        saving = isBatchOperating,
        onDismiss = { if (!isBatchOperating) batchEditOpen = false },
        onRestrictChange = { batchEditRestrict = it },
        onToggleTag = { tag ->
            batchEditTags = if (tag in batchEditTags) batchEditTags - tag else batchEditTags + tag
        },
        onCreateTag = { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) {
                if (trimmed !in batchEditTags) batchEditTags = batchEditTags + trimmed
                if (batchExtraTags.none { it.name == trimmed }) {
                    batchExtraTags = batchExtraTags + com.pixiv.api.model.BookmarkTag(name = trimmed, is_registered = true)
                }
            }
        },
        onConfirm = {
            viewModel.batchEditBookmarks(
                type = type,
                selectedIds = activeBatchTargets,
                restrict = batchEditRestrict,
                tags = batchEditTags,
            ) {
                batchEditOpen = false
                exitSelection()
            }
        },
        warningHint = stringResource(R.string.bookmark_batch_overwrite_hint),
    )
}

/**
 * 收藏页双层导航筛选头：
 * 一级为「插画 / 小说」胶囊分段（驱动 Pager 滑动切换），
 * 二级为紧凑筛选条，将「公开 / 私密」轻量化筛选芯片与「标签」下拉胶囊收敛在同一行。
 */
@Composable
private fun BookmarkFilterHeader(
    selectedPage: Int,
    onSelectPage: (Int) -> Unit,
    restrict: BookmarkRestrict,
    onSelectRestrict: (BookmarkRestrict) -> Unit,
    tags: List<com.pixiv.api.model.BookmarkTag>,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PillSegmentedRow(
            options = BookmarkType.entries.mapIndexed { index, tab -> index to tab.labelRes },
            selected = selectedPage,
            onSelect = onSelectPage,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.xxs,
                    bottom = Spacing.xs,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            BookmarkRestrictChip(
                label = stringResource(BookmarkRestrict.PUBLIC.labelRes),
                icon = Icons.Outlined.Public,
                selected = restrict == BookmarkRestrict.PUBLIC,
                accent = SettingAccentBlue,
                onClick = { onSelectRestrict(BookmarkRestrict.PUBLIC) },
            )
            BookmarkRestrictChip(
                label = stringResource(BookmarkRestrict.PRIVATE.labelRes),
                icon = Icons.Outlined.Lock,
                selected = restrict == BookmarkRestrict.PRIVATE,
                accent = SettingAccentViolet,
                onClick = { onSelectRestrict(BookmarkRestrict.PRIVATE) },
            )
            Spacer(Modifier.weight(1f))
            if (tags.isNotEmpty()) {
                var tagMenuExpanded by remember { mutableStateOf(false) }
                PillSelectButton(
                    label = selectedTag ?: stringResource(R.string.bookmark_tag_all),
                    leadingIcon = Icons.Filled.Tag,
                    expanded = tagMenuExpanded,
                    onExpandedChange = { tagMenuExpanded = it },
                    active = selectedTag != null,
                    accent = SettingAccentPink,
                    maxLabelWidth = 120.dp,
                ) { dismiss ->
                    PillSelectMenuItem(
                        text = stringResource(R.string.bookmark_tag_all),
                        selected = selectedTag == null,
                        accent = SettingAccentPink,
                        onClick = {
                            onSelectTag(null)
                            dismiss()
                        },
                    )
                    tags.forEach { tag ->
                        val tagName = tag.name.orEmpty()
                        if (tagName.isNotBlank()) {
                            PillSelectMenuItem(
                                text = tagName,
                                selected = selectedTag == tagName,
                                accent = SettingAccentPink,
                                onClick = {
                                    onSelectTag(tagName)
                                    dismiss()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 二级可见性筛选胶囊（公开 / 私密）：32dp 轻量化高度，与标签 [PillSelectButton] 视觉对齐。 */
@Composable
private fun BookmarkRestrictChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val colorScheme = MaterialTheme.colorScheme
    val resolvedAccent = resolveAccent(accent)
    val dark = colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f

    Surface(
        onClick = {
            if (!selected) {
                haptic(PixivHaptics.HapticCue.SELECT)
                onClick()
            }
        },
        interactionSource = interaction,
        shape = AppShapes.pill,
        color = if (selected) resolvedAccent.copy(alpha = pillAlpha) else colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 0.5.dp,
            color = if (selected) {
                resolvedAccent.copy(alpha = if (dark) 0.48f else 0.36f)
            } else {
                colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
        modifier = Modifier
            .height(Sizes.s32)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            }
            .pressScale(interaction),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) resolvedAccent else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.s16),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) resolvedAccent else colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** 插画收藏：三态门槛 + 瀑布流。 */
@Composable
private fun BookmarkIllustList(
    paged: PagedState<com.pixiv.api.model.Illust>,
    selectedTag: String?,
    onClearTag: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    isCurrentPage: Boolean,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
) {
    PagedFeed(
        paged = paged,
        emptyText = stringResource(
            if (selectedTag != null) R.string.bookmark_tag_empty else R.string.bookmark_empty,
        ),
        emptyActionLabel = if (selectedTag != null) stringResource(R.string.bookmark_clear_tag) else null,
        onEmptyAction = if (selectedTag != null) onClearTag else null,
        onRetry = onRetry,
    ) { state ->
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        IllustWaterfallGrid(
            illusts = state.items,
            onItemClick = onOpenIllust,
            onLoadMore = onLoadMore,
            hasMore = isCurrentPage && state.hasMore,
            isLoadingMore = state.isLoadingMore,
            error = state.error,
            contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, top = Spacing.xs, bottom = Spacing.xl + navBarBottom),
            onToggleFavorite = onToggleFavorite,
            onOpenUser = onOpenUser,
            selectionMode = selectionMode,
            selectedIds = selectedIds,
            onToggleSelect = onToggleSelect,
        )
    }
}

/** 小说收藏：三态门槛 + NovelCard 列表。 */
@Composable
private fun BookmarkNovelList(
    paged: PagedState<com.pixiv.api.model.Novel>,
    selectedTag: String?,
    onClearTag: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onTagClick: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    isCurrentPage: Boolean,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
) {
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    val contentFilter = LocalContentFilter.current
    PagedFeed(
        paged = paged,
        emptyText = stringResource(
            if (selectedTag != null) R.string.bookmark_tag_empty else R.string.bookmark_empty,
        ),
        emptyActionLabel = if (selectedTag != null) stringResource(R.string.bookmark_clear_tag) else null,
        onEmptyAction = if (selectedTag != null) onClearTag else null,
        onRetry = onRetry,
    ) { state ->
        val visible = remember(state.items, contentFilter) {
            if (contentFilter.isActive) state.items.filter { contentFilter.accepts(it) } else state.items
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect(
            state = listState,
            itemCount = visible.size,
            hasMore = isCurrentPage && state.hasMore,
            isLoadingMore = state.isLoadingMore,
            error = state.error,
            onLoadMore = onLoadMore,
        )
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.xl + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            items(visible, key = { it.id }) { novel ->
                NovelCard(
                    novel = novel.toCardData(),
                    onClick = { onOpenNovel(novel.id) },
                    onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                    onToggleFavorite = { fav -> onToggleFavorite(novel.id, fav) },
                    onTagClick = onTagClick,
                    onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
                    modifier = animateFeedItem(Modifier, motionScheme),
                    selectionMode = selectionMode,
                    selected = novel.id in selectedIds,
                    onToggleSelect = onToggleSelect?.let { toggle -> { toggle(novel.id) } },
                )
            }
            loadMoreFooter(
                hasMore = isCurrentPage && state.hasMore,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = onLoadMore,
                error = state.error,
            )
        }
    }
}
