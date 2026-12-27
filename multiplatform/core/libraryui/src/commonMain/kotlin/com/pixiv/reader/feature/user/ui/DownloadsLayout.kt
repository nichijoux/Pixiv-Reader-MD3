package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.core.database.entity.ExportOpenMethod
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import com.pixiv.reader.core.common.download.DownloadRow
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.ListWindow
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.user.state.DownloadFilter
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private const val DOWNLOAD_PAGE_SIZE = 60

@Composable
fun <T : Any> DownloadsPage(
    formats: Map<DownloadFilter, List<String>>,
    batches: List<BatchProgress>,
    pages: PageActions,
    onCancelBatch: (Long) -> Unit,
    onRetryBatch: (Long) -> Unit,
    onResumeBatch: (Long) -> Unit = onRetryBatch,
    onDismissBatch: (Long) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
    links: @Composable (DownloadListFilter, Boolean) -> Unit,
    page: @Composable (DownloadFilter, DownloadListFilter, Int) -> ListWindow<T>?,
    itemKey: (T) -> String,
    row: (T) -> DownloadRow,
    title: (T) -> String,
    removeMessage: @Composable (String) -> String = { stringResource(Res.string.downloads_delete_message, it) },
    progress: @Composable (T) -> Int,
    onRetry: (T) -> Unit,
    onRemove: (entry: T, cancel: Boolean, deleteFiles: Boolean) -> Unit,
    published: (T) -> Boolean,
    localBooks: Set<String> = emptySet(),
    seed: (T) -> Work? = { null },
    openGallery: (T) -> Unit,
    openBook: (T) -> Unit,
    openFile: (T) -> Unit,
    card: @Composable (T, DownloadBadge, (@Composable () -> Unit)?, () -> Unit) -> Unit,
) {
    fun open(entry: T) {
        val target = row(entry).target
        when (target.openMethod(published(entry), localBooks)) {
            ExportOpenMethod.IN_APP -> if (target.type == "illust") openGallery(entry) else openBook(entry)
            ExportOpenMethod.SYSTEM -> openFile(entry)
            ExportOpenMethod.NONE -> {
                val work = seed(entry)
                when {
                    work != null -> pages.navigate(Destination.Detail(work))
                    target.type == "novel" -> pages.openNovel(target.id)
                    else -> pages.openIllust(target.id)
                }
            }
        }
    }
    var pending by remember { mutableStateOf<Pair<T, Boolean>?>(null) }
    DownloadsLayout(
        formats, pages.back, snackbarHost,
        banner = { BatchDownloadBannerList(batches, onCancelBatch, onRetryBatch, onResumeBatch, onDismissBatch) },
        links = links,
    ) { tab, filter, reset ->
        var limit by rememberSaveable(tab, filter) { mutableIntStateOf(DOWNLOAD_PAGE_SIZE) }
        val window = key(tab, filter) { page(tab, filter, limit) } ?: return@DownloadsLayout LoadingBox()
        if (filter.active && window.entries.isEmpty()) {
            FilteredDownloadsEmpty(reset)
        } else {
            DownloadItems(
                tab, window, itemKey, row, progress, loadingMore = limit > window.limit,
                onLoadMore = { limit = window.limit + DOWNLOAD_PAGE_SIZE },
                onRetry = onRetry,
                onDelete = { item -> pending = item to row(item).canCancel },
                onOpen = ::open,
                card = card,
            )
        }
    }
    // 确认期间刷新、换筛选或同键重试，仍然只提交点击时的记录和操作。
    pending?.let { (entry, cancel) ->
        val name = title(entry)
        var deleteFiles by remember(entry, cancel) { mutableStateOf(false) }
        ConfirmDialog(
            title = stringResource(if (cancel) Res.string.update_action_cancel_download else Res.string.downloads_delete_title),
            message = if (cancel) name else null,
            bodyContent = if (cancel) null else ({
                Text(
                    text = if (deleteFiles) stringResource(Res.string.downloads_delete_owned, name) else removeMessage(name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = Spacing.sm)
                        .clip(AppShapes.card)
                        .toggleable(deleteFiles, role = Role.Checkbox) { deleteFiles = it }
                        .padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = deleteFiles, onCheckedChange = null)
                    Text(
                        stringResource(Res.string.downloads_delete_files),
                        modifier = Modifier.padding(start = Spacing.sm),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }),
            confirmText = stringResource(if (cancel) Res.string.update_action_cancel_download else Res.string.common_delete),
            onDismiss = { pending = null },
            onConfirm = {
                pending = null
                onRemove(entry, cancel, !cancel && deleteFiles)
            },
        )
    }
}

@Composable
fun <T> DownloadItems(
    tab: DownloadFilter,
    page: ListWindow<T>,
    itemKey: (T) -> String,
    row: (T) -> DownloadRow,
    progress: @Composable (T) -> Int,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onRetry: (T) -> Unit,
    onDelete: (T) -> Unit,
    onOpen: (T) -> Unit,
    card: @Composable (T, DownloadBadge, (@Composable () -> Unit)?, () -> Unit) -> Unit,
) {
    when (tab) {
        DownloadFilter.ILLUST -> IllustDownloadGrid(
            page.entries, itemKey, row, progress, page.hasMore, loadingMore, onLoadMore, onRetry, onDelete,
        ) { entry, badge -> card(entry, badge, null) { onOpen(entry) } }
        DownloadFilter.NOVEL -> NovelDownloadColumn(
            page.entries, itemKey, row, progress, page.hasMore, loadingMore, onLoadMore, onRetry, onDelete,
        ) { entry, item ->
            card(entry, DownloadBadge.None, { DownloadFormatBadge(item.target.format) }) { onOpen(entry) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadsLayout(
    formats: Map<DownloadFilter, List<String>>,
    onBack: () -> Unit,
    snackbarHost: @Composable () -> Unit = {},
    banner: @Composable () -> Unit = {},
    links: @Composable (DownloadListFilter, Boolean) -> Unit = { _, _ -> },
    content: @Composable (DownloadFilter, DownloadListFilter, () -> Unit) -> Unit,
) {
    var queueFilter by rememberSaveable { mutableStateOf(DownloadQueueFilter.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchDialogOpen by rememberSaveable { mutableStateOf(false) }
    var selectedFormat by rememberSaveable { mutableStateOf<String?>(null) }
    val pagerState = rememberPagerState(pageCount = { DownloadFilter.entries.size })
    val currentTab = DownloadFilter.entries[pagerState.currentPage]
    val activeFormats = formats[currentTab].orEmpty()
    val effectiveSelectedFormat = selectedFormat?.takeIf { it in activeFormats }
    val searchAccent = resolveAccent(SettingAccentBlue)

    val activeFilter = DownloadListFilter(queueFilter, searchQuery.trim(), effectiveSelectedFormat)

    Scaffold(
        snackbarHost = snackbarHost,
        topBar = {
            BackTopAppBar(
                title = stringResource(Res.string.downloads_title),
                onBack = onBack,
                actions = {
                    if (currentTab == DownloadFilter.ILLUST) {
                        // 列表在确认期间变空只隐藏入口，已打开的导出继续使用原快照。
                        links(activeFilter, activeFormats.isNotEmpty())
                    }
                    IconButton(onClick = { searchDialogOpen = true }) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(Res.string.downloads_search_title),
                            tint = if (searchQuery.isNotBlank()) searchAccent else LocalContentColor.current,
                        )
                    }
                    DownloadFilterSelect(
                        selectedQueue = queueFilter,
                        onSelectQueue = { queueFilter = it },
                        formats = activeFormats,
                        selectedFormat = effectiveSelectedFormat,
                        onSelectFormat = { selectedFormat = it },
                        onReset = {
                            queueFilter = DownloadQueueFilter.ALL
                            selectedFormat = null
                        },
                        modifier = Modifier.padding(end = Spacing.sm),
                    )
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                banner()
                SegmentedPager(
                    tabs = DownloadFilter.entries,
                    onSelect = {},
                    tabLabel = { it.labelRes },
                    state = pagerState,
                    pagerModifier = Modifier.weight(1f),
                    between = {
                        if (searchQuery.isNotBlank()) {
                            ActiveDownloadSearchBar(
                                query = searchQuery,
                                onEdit = { searchDialogOpen = true },
                                onClear = { searchQuery = "" },
                            )
                        }
                    },
                    pageContent = { _, tab ->
                        val tabFormats = formats[tab] ?: return@SegmentedPager LoadingBox()
                        val filter = activeFilter.copy(format = selectedFormat?.takeIf { it in tabFormats })
                        content(tab, filter) {
                            queueFilter = DownloadQueueFilter.ALL
                            searchQuery = ""
                            selectedFormat = null
                        }
                    },
                )
            }
        }
    }

    if (searchDialogOpen) {
        DownloadSearchDialog(
            initialQuery = searchQuery,
            onApply = { query ->
                searchQuery = query.trim()
                searchDialogOpen = false
            },
            onClear = {
                searchQuery = ""
                searchDialogOpen = false
            },
            onDismiss = { searchDialogOpen = false },
        )
    }
}

@Composable
private fun FilteredDownloadsEmpty(onReset: () -> Unit) {
    EmptyBox(
        text = stringResource(Res.string.downloads_filter_empty),
        actionLabel = stringResource(Res.string.downloads_filter_reset),
        onAction = onReset,
    )
}
