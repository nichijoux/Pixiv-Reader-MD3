package com.pixiv.reader.feature.user.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenLocalReader: (DownloadEntryEntity) -> Unit,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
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
    var exportLinksMenuOpen by remember { mutableStateOf(false) }
    var exportingLinks by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { DownloadFilter.entries.size })
    val downloadsByType = remember(entries) {
        entries.asSequence().filter { it.targetType in DOWNLOAD_TARGET_TYPES }
            .groupBy { if (it.targetType == "novel") DownloadFilter.NOVEL else DownloadFilter.ILLUST }
            .mapValues { (_, values) -> values.sortedBy { downloadQueuePriority(it.status) } }
    }
    val currentTab = DownloadFilter.entries[pagerState.currentPage]
    val activeTabEntries = downloadsByType[currentTab].orEmpty()
    val activeFormats = remember(activeTabEntries) { availableDownloadFormats(activeTabEntries) }
    val effectiveSelectedFormat = selectedFormat?.takeIf { it in activeFormats }
    val searchAccent = resolveAccent(SettingAccentBlue)

    fun exportUrls(share: Boolean) {
        if (exportingLinks) return
        val targets = if (currentTab == DownloadFilter.ILLUST) activeTabEntries else emptyList()
        if (targets.isEmpty()) {
            scope.launch {
                notificationHostState.show(resources.getString(R.string.downloads_export_links_empty), NotificationType.Info)
            }
            return
        }
        exportingLinks = true
        scope.launch {
            try {
                val urls = viewModel.collectOriginalUrls(targets)
                if (urls.isEmpty()) {
                    notificationHostState.show(resources.getString(R.string.downloads_export_links_empty), NotificationType.Info)
                    return@launch
                }
                val text = urls.joinToString("\n")
                if (share) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(shareIntent, resources.getString(R.string.downloads_export_links_title)),
                        )
                    }
                } else {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("pixiv_urls", text))
                    notificationHostState.show(
                        resources.getString(R.string.downloads_export_links_copied, urls.size),
                        NotificationType.Success,
                    )
                }
            } finally {
                exportingLinks = false
            }
        }
    }

    Scaffold(
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.downloads_title),
                onBack = onBack,
                actions = {
                    if (currentTab == DownloadFilter.ILLUST && activeTabEntries.isNotEmpty()) {
                        Box {
                            IconButton(
                                onClick = { exportLinksMenuOpen = true },
                                enabled = !exportingLinks,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Link,
                                    contentDescription = stringResource(R.string.downloads_export_links_title),
                                )
                            }
                            DropdownMenu(
                                expanded = exportLinksMenuOpen,
                                onDismissRequest = { exportLinksMenuOpen = false },
                                shape = AppShapes.large,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_export_links_copy)) },
                                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        exportLinksMenuOpen = false
                                        exportUrls(share = false)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_export_links_share)) },
                                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                    onClick = {
                                        exportLinksMenuOpen = false
                                        exportUrls(share = true)
                                    },
                                )
                            }
                        }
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
                        val entriesForTab = downloadsByType[tab].orEmpty()
                        val tabFormats = remember(entriesForTab) { availableDownloadFormats(entriesForTab) }
                        val tabFormat = selectedFormat?.takeIf { it in tabFormats }
                        val trimmedQuery = searchQuery.trim()
                        val visibleEntries = remember(entriesForTab, queueFilter, trimmedQuery, tabFormat) {
                            entriesForTab.filter { entry ->
                                val matchesStatus = when (queueFilter) {
                                    DownloadQueueFilter.ALL -> true
                                    DownloadQueueFilter.ACTIVE -> downloadQueuePriority(entry.status) == 0
                                    DownloadQueueFilter.FAILED -> entry.status == DownloadEntryEntity.STATUS_FAILED
                                    DownloadQueueFilter.DONE -> entry.status == DownloadEntryEntity.STATUS_DONE
                                }
                                matchesStatus &&
                                    (tabFormat == null || entry.format == tabFormat) &&
                                    entry.matchesDownloadQuery(trimmedQuery)
                            }
                        }
                        val hasActiveFilters = queueFilter != DownloadQueueFilter.ALL ||
                            tabFormat != null ||
                            trimmedQuery.isNotEmpty()
                        if (visibleEntries.isEmpty() && hasActiveFilters) {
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
                        when (tab) {
                            DownloadFilter.ILLUST -> IllustDownloadList(
                                entries = visibleEntries,
                                onOpenIllust = onOpenIllust,
                                onOpenFile = { entry ->
                                    if (!openWithSystemApp(context, entry)) showOpenFailed()
                                },
                                onRetry = onRetry,
                                onDelete = requestDelete,
                            )
                            DownloadFilter.NOVEL -> NovelDownloadList(
                                entries = visibleEntries,
                                context = context,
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
