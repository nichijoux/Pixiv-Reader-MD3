package com.pixiv.reader.feature.bookmark

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.list.PagedFeed
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
fun BookmarkRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    // 小说分区标签搜小说类型；空则复用 [onSearchTag]
    onNovelSearchTag: ((String) -> Unit)? = null,
    viewModel: BookmarkViewModel = hiltViewModel(),
) {
    val type by viewModel.type.collectAsStateWithLifecycle()
    val restrict by viewModel.restrict.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val selectedTag by viewModel.selectedTag.collectAsStateWithLifecycle()
    val detail = rememberWorkDetailState(type, restrict, selectedTag)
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

    LaunchedEffect(detail.selected, visibleIds) {
        detail.closeIfMissing(visibleIds)
    }
    LaunchedEffect(type, restrict, selectedTag) {
        if (selectionMode) exitSelection()
    }

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    BookmarkScreen(
        detail = detail,
        selecting = selectionMode,
        hasVisible = visibleIds.isNotEmpty(),
        onSelectionChange = { if (it) selectionMode = true else exitSelection() },
        onBack = onBack,
        onOpenIllust = onOpenIllust,
        onOpenNovel = onOpenNovel,
        notifications = { NotificationHost(notificationHostState, modifier = it) },
        detailPane = detailPane,
    ) { openIllust, openNovel ->
        BookmarkPages(
            type = type,
            onSelectType = viewModel::selectType,
            selecting = selectionMode,
            restrict = restrict,
            onSelectRestrict = viewModel::selectRestrict,
            tags = remember(tags) { tags.map { it.name } },
            selectedTag = selectedTag,
            onSelectTag = viewModel::selectTag,
            selectionBar = {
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
            },
        ) { tab, current ->
            // 重试与触底分别绑定页面类型，预组合的相邻页不触发续页。
            when (tab) {
                BookmarkType.ILLUST -> BookmarkIllustList(
                    paged = viewModel.illustPaged,
                    selectedTag = selectedTag,
                    onClearTag = { viewModel.selectTag(null) },
                    onOpenIllust = openIllust,
                    onOpenUser = onOpenUser,
                    onToggleFavorite = viewModel::toggleIllustFavorite,
                    onRetry = { viewModel.retry(tab) },
                    onLoadMore = { viewModel.loadMore(tab) },
                    isCurrentPage = current,
                    selectionMode = selectionMode && current,
                    selectedIds = selectedIds,
                    onToggleSelect = { id ->
                        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                    },
                )
                BookmarkType.NOVEL -> BookmarkNovelList(
                    paged = viewModel.novelPaged,
                    selectedTag = selectedTag,
                    onClearTag = { viewModel.selectTag(null) },
                    onOpenNovel = openNovel,
                    onOpenUser = onOpenUser,
                    onOpenSeries = onOpenSeries,
                    onToggleFavorite = viewModel::toggleNovelFavorite,
                    onTagClick = onNovelSearchTag ?: onSearchTag,
                    onRetry = { viewModel.retry(tab) },
                    onLoadMore = { viewModel.loadMore(tab) },
                    isCurrentPage = current,
                    selectionMode = selectionMode && current,
                    selectedIds = selectedIds,
                    onToggleSelect = { id ->
                        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                    },
                )
            }
        }
    }

    val activeBatchTargets = selectedIds.intersect(visibleIds)
    if (batchRemoveConfirm) {
        RemoveBookmarksDialog(
            count = activeBatchTargets.size,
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
        BookmarkNovelItems(
            state = state.copy(items = visible, hasMore = isCurrentPage && state.hasMore),
            rawCount = state.items.size,
            key = { it.id },
            onLoadMore = onLoadMore,
        ) { novel, modifier ->
            NovelCard(
                novel = novel.toCardData(),
                onClick = { onOpenNovel(novel.id) },
                onOpenAuthor = { novel.user?.id?.let(onOpenUser) },
                onToggleFavorite = { fav -> onToggleFavorite(novel.id, fav) },
                onTagClick = onTagClick,
                onSeriesClick = { novel.series?.id?.let(onOpenSeries) },
                modifier = modifier,
                selectionMode = selectionMode,
                selected = novel.id in selectedIds,
                onToggleSelect = onToggleSelect?.let { toggle -> { toggle(novel.id) } },
            )
        }
    }
}
