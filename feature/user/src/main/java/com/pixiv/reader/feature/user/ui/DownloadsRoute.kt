package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.feature.user.state.DownloadFilter
import com.pixiv.reader.feature.user.state.DownloadsViewModel
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.database.entity.ExportOpenMethod
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import kotlinx.coroutines.launch

private const val DOWNLOAD_PAGE_SIZE = 60

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenLocalIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenLocalReader: (DownloadEntryEntity) -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val formats by viewModel.formats.collectAsStateWithLifecycle()
    val progress = viewModel.progress.collectAsStateWithLifecycle()
    val visibleBatches by viewModel.visibleBatches.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val notificationHostState = rememberNotificationHostState()
    val openFailedMessage = stringResource(R.string.downloads_open_failed)
    val deleteBlockedMessage = stringResource(R.string.downloads_delete_blocked_by_batch)
    val retryFailed = stringResource(R.string.downloads_failed)
    val onRetry: (DownloadEntryEntity) -> Unit = { entry ->
        viewModel.retry(entry) {
            scope.launch { notificationHostState.show(retryFailed, NotificationType.Error) }
        }
    }
    val showOpenFailed: () -> Unit = {
        scope.launch { notificationHostState.show(openFailedMessage, NotificationType.Error) }
    }
    var pendingDelete by remember { mutableStateOf<DownloadEntryEntity?>(null) }
    val requestDelete: (DownloadEntryEntity) -> Unit = { entry ->
        if (entry.activeBatchId != null) {
            scope.launch { notificationHostState.show(deleteBlockedMessage, NotificationType.Info) }
        } else {
            pendingDelete = entry
        }
    }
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
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.downloads_title),
                onBack = onBack,
                actions = {
                    if (currentTab == DownloadFilter.ILLUST && activeFormats.isNotEmpty()) {
                        DownloadLinkMenu(
                            snapshot = viewModel::linkSnapshot,
                            filter = activeFilter,
                            collect = viewModel::collectOriginalUrls,
                            notify = { message, type -> scope.launch { notificationHostState.show(message, type) } },
                        )
                    }
                    IconButton(onClick = { searchDialogOpen = true }) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(R.string.downloads_search_title),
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
                BatchDownloadBannerList(
                    batches = visibleBatches,
                    onCancel = viewModel::cancelBatch,
                    onRetryFailed = viewModel::retryFailedBatch,
                    onResumePaused = viewModel::resumePausedBatch,
                    onDismiss = viewModel::dismissBatch,
                )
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
                        var limit by rememberSaveable(tab, filter) { mutableIntStateOf(DOWNLOAD_PAGE_SIZE) }
                        val page = key(tab, filter) {
                            remember(viewModel, limit) {
                                viewModel.entries(tab, filter.format, filter.queue.priority, filter.query, limit)
                            }.collectAsStateWithLifecycle(initialValue = null).value
                        } ?: return@SegmentedPager LoadingBox()
                        if (page.entries.isEmpty() && filter.active) {
                            EmptyBox(
                                text = stringResource(R.string.downloads_filter_empty),
                                actionLabel = stringResource(R.string.downloads_reset_filter),
                                onAction = {
                                    queueFilter = DownloadQueueFilter.ALL
                                    searchQuery = ""
                                    selectedFormat = null
                                },
                            )
                            return@SegmentedPager
                        }
                        val loadMore = { limit = page.limit + DOWNLOAD_PAGE_SIZE }
                        when (tab) {
                            DownloadFilter.ILLUST -> IllustDownloadList(
                                page = page,
                                progress = progress,
                                loadingMore = limit > page.limit,
                                onLoadMore = loadMore,
                                onOpenIllust = onOpenIllust,
                                onOpenLocalIllust = onOpenLocalIllust,
                                onOpenFile = { entry ->
                                    if (!openWithSystemApp(context, entry)) showOpenFailed()
                                },
                                onRetry = onRetry,
                                onDelete = requestDelete,
                            )
                            DownloadFilter.NOVEL -> NovelDownloadList(
                                page = page,
                                progress = progress,
                                loadingMore = limit > page.limit,
                                onLoadMore = loadMore,
                                onOpen = { entry ->
                                    if (!entry.hasPublishedNovel) {
                                        onOpenNovel(entry.targetId)
                                    } else {
                                        when (ExportFormat.from(entry.format)?.openMethod) {
                                            ExportOpenMethod.IN_APP -> onOpenLocalReader(entry)
                                            ExportOpenMethod.SYSTEM ->
                                                if (!openWithSystemApp(context, entry)) showOpenFailed()
                                            else -> onOpenNovel(entry.targetId)
                                        }
                                    }
                                },
                                onRetry = onRetry,
                                onDelete = requestDelete,
                            )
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

    pendingDelete?.let { entry ->
        ConfirmDialog(
            title = stringResource(R.string.downloads_delete_title),
            message = stringResource(R.string.downloads_delete_message, entry.title.orEmpty()),
            confirmText = stringResource(com.pixiv.reader.core.ui.R.string.common_delete),
            onConfirm = {
                viewModel.delete(entry) { messageRes ->
                    scope.launch { notificationHostState.show(resources.getString(messageRes), NotificationType.Error) }
                }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
