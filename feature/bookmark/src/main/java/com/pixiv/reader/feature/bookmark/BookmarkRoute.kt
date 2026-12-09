package com.pixiv.reader.feature.bookmark

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.list.PagedFeed
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.card.toCardData
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.Spacing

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
    val contentFilter = LocalContentFilter.current
    val visibleIllustIds = remember(illustItems, contentFilter) {
        illustItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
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
                    if (tags.isNotEmpty()) {
                        var tagMenuExpanded by remember { mutableStateOf(false) }
                        PillSelectButton(
                            label = selectedTag ?: stringResource(R.string.bookmark_tag_all),
                            leadingIcon = Icons.Filled.Tag,
                            expanded = tagMenuExpanded,
                            onExpandedChange = { tagMenuExpanded = it },
                            active = selectedTag != null,
                            accent = SettingAccentPink,
                            modifier = Modifier.padding(end = Spacing.xs),
                        ) { dismiss ->
                            PillSelectMenuItem(
                                text = stringResource(R.string.bookmark_tag_all),
                                selected = selectedTag == null,
                                accent = SettingAccentPink,
                                onClick = {
                                    viewModel.selectTag(null)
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
                                            viewModel.selectTag(tagName)
                                            dismiss()
                                        },
                                    )
                                }
                            }
                        }
                    }
                    if (type == BookmarkType.ILLUST && visibleIllustIds.isNotEmpty()) {
                        IconButton(
                            onClick = { if (selectionMode) exitSelection() else selectionMode = true },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Checklist,
                                contentDescription = stringResource(CoreUiR.string.select_mode_cd),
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
                val pagerState = rememberPagerState(
                    initialPage = BookmarkType.entries.indexOf(type).coerceAtLeast(0),
                    pageCount = { BookmarkType.entries.size },
                )
                SegmentedPager(
                    tabs = BookmarkType.entries,
                    state = pagerState,
                    onSelect = viewModel::selectType,
                    tabLabel = { it.labelRes },
                    pagerModifier = Modifier.weight(1f),
                    between = {
                        PillSegmentedRow(
                            options = BookmarkRestrict.entries.map { it to it.labelRes },
                            selected = restrict,
                            onSelect = viewModel::selectRestrict,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                        )
                        AnimatedVisibility(
                            visible = selectionMode && type == BookmarkType.ILLUST,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            val activeSelected = selectedIds.intersect(visibleIllustIds)
                            val allSelected = visibleIllustIds.isNotEmpty() && activeSelected.size == visibleIllustIds.size
                            SelectionBatchBar(
                                selectedCount = activeSelected.size,
                                allSelected = allSelected,
                                onToggleSelectAll = {
                                    selectedIds = if (allSelected) emptySet() else visibleIllustIds
                                },
                                onDownload = {
                                    viewModel.downloadSelectedIllusts(activeSelected)
                                    exitSelection()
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
                        }
                    },
                    pageContent = { _, tab ->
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
                                selectionMode = selectionMode,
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
                            )
                        }
                    },
                )
            }
        }
    }

    val activeBatchTargets = selectedIds.intersect(visibleIllustIds)
    if (batchRemoveConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.bookmark_batch_remove_title),
            message = stringResource(R.string.bookmark_batch_remove_message, activeBatchTargets.size),
            confirmText = stringResource(R.string.bookmark_batch_remove_confirm),
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                batchRemoveConfirm = false
                viewModel.batchUnbookmarkIllusts(activeBatchTargets, ::exitSelection)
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
            viewModel.batchEditIllustBookmarks(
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
