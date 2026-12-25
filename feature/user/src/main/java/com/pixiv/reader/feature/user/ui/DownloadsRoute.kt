package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.database.entity.ExportOpenMethod
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.download.downloadRow
import com.pixiv.reader.core.ui.R as UiR
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.DownloadFilter
import com.pixiv.reader.feature.user.state.DownloadsViewModel
import kotlinx.coroutines.launch

private const val DOWNLOAD_PAGE_SIZE = 60

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenLocalIllust: (DownloadEntryEntity) -> Unit,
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
    val requestDelete: (DownloadEntryEntity) -> Unit = { pendingDelete = it }
    DownloadsLayout(
        formats = formats,
        onBack = onBack,
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        banner = {
            BatchDownloadBannerList(
                batches = remember(visibleBatches) { visibleBatches.map { it.progress() } },
                onCancel = viewModel::cancelBatch,
                onRetryFailed = viewModel::retryFailedBatch,
                onResumePaused = viewModel::resumePausedBatch,
                onDismiss = viewModel::dismissBatch,
            )
        },
        links = { activeFilter, visible ->
            DownloadLinkMenu(
                visible = visible,
                connectionCheck = viewModel::linkCheck,
                snapshot = viewModel::linkSnapshot,
                filter = activeFilter,
                collect = viewModel::collectOriginalUrls,
                notify = { message, type -> scope.launch { notificationHostState.show(message, type) } },
            )
        },
    ) { tab, filter, reset ->
        var limit by rememberSaveable(tab, filter) { mutableIntStateOf(DOWNLOAD_PAGE_SIZE) }
        val page = key(tab, filter) {
            remember(viewModel, limit) {
                viewModel.entries(tab, filter.format, filter.queue.priority, filter.query, limit)
            }.collectAsStateWithLifecycle(initialValue = null).value
        } ?: return@DownloadsLayout LoadingBox()
        if (page.entries.isEmpty() && filter.active) {
            FilteredDownloadsEmpty(reset)
            return@DownloadsLayout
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
    }

    pendingDelete?.let { entry ->
        val cancel = entry.downloadRow().canCancel
        ConfirmDialog(
            title = stringResource(if (cancel) UiR.string.update_action_cancel_download else R.string.downloads_delete_title),
            message = if (cancel) entry.title.orEmpty() else stringResource(R.string.downloads_delete_message, entry.title.orEmpty()),
            confirmText = stringResource(if (cancel) UiR.string.update_action_cancel_download else UiR.string.common_delete),
            onConfirm = {
                viewModel.cancelOrDelete(entry) { messageRes ->
                    scope.launch { notificationHostState.show(resources.getString(messageRes), NotificationType.Error) }
                }
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

private fun BatchDownloadEntity.progress() = BatchProgress(
    id = id,
    targetUserId = targetUserId,
    targetUserName = targetUserName,
    targetUserAvatarUrl = targetUserAvatarUrl,
    unmeteredOnly = BatchDownloadSpec.fromJson(configJson)?.unmeteredOnly != false,
    status = when (status) {
        BatchDownloadEntity.STATUS_PAUSED_AUTH -> BatchStage.PAUSED_AUTH
        BatchDownloadEntity.STATUS_RUNNING -> BatchStage.RUNNING
        BatchDownloadEntity.STATUS_PARTIAL_FAILED -> BatchStage.PARTIAL_FAILED
        BatchDownloadEntity.STATUS_FAILED -> BatchStage.FAILED
        BatchDownloadEntity.STATUS_DONE -> BatchStage.DONE
        BatchDownloadEntity.STATUS_CANCELLED -> BatchStage.CANCELLED
        BatchDownloadEntity.STATUS_QUEUED -> BatchStage.QUEUED
        BatchDownloadEntity.STATUS_WAITING_NETWORK -> BatchStage.WAITING_NETWORK
        BatchDownloadEntity.STATUS_SCANNING -> BatchStage.SCANNING
        BatchDownloadEntity.STATUS_WAITING_RETRY -> BatchStage.WAITING_RETRY
        else -> BatchStage.FAILED
    },
    discoveredCount = discoveredCount,
    completedCount = completedCount,
    skippedCount = skippedCount,
    failedCount = failedCount,
    currentItemTitle = currentItemTitle,
    lastErrorCode = when (lastErrorCode) {
        BatchDownloadEntity.ERROR_RATE_LIMITED -> BatchIssue.RATE_LIMITED
        BatchDownloadEntity.ERROR_DISK_LOW -> BatchIssue.DISK_LOW
        BatchDownloadEntity.ERROR_SAF_REVOKED -> BatchIssue.SAF_REVOKED
        BatchDownloadEntity.ERROR_SCAN_STALLED -> BatchIssue.SCAN_STALLED
        else -> null
    },
)
