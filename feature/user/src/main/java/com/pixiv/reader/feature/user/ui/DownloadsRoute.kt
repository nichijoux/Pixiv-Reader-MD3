package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.pixiv.reader.core.database.entity.target
import com.pixiv.reader.feature.user.data.useLocalImages
import com.pixiv.reader.core.database.entity.ExportOpenMethod
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.download.downloadRow
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.DownloadsViewModel
import kotlinx.coroutines.launch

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
    DownloadsPage(
        formats = formats,
        batches = remember(visibleBatches) { visibleBatches.map { it.progress() } },
        onBack = onBack,
        onCancelBatch = viewModel::cancelBatch,
        onRetryBatch = viewModel::retryFailedBatch,
        onResumeBatch = viewModel::resumePausedBatch,
        onDismissBatch = viewModel::dismissBatch,
        snackbarHost = { NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding()) },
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
        page = { tab, filter, limit ->
            remember(viewModel, tab, filter, limit) {
                viewModel.entries(tab, filter.format, filter.queue.priority, filter.query, limit)
            }.collectAsStateWithLifecycle(initialValue = null).value
        },
        itemKey = DownloadEntryEntity::itemKey,
        row = DownloadEntryEntity::downloadRow,
        title = { it.title.orEmpty() },
        progress = { it.liveProgress(progress) },
        onRetry = onRetry,
        onRemove = { entry, _ ->
            viewModel.cancelOrDelete(entry) { messageRes ->
                scope.launch { notificationHostState.show(resources.getString(messageRes), NotificationType.Error) }
            }
        },
        onOpen = { entry ->
            val local = entry.useLocalImages() || entry.hasPublishedNovel ||
                (entry.targetType == "ugoira" && entry.status == DownloadEntryEntity.STATUS_DONE)
            when (entry.target.openMethod(local)) {
                ExportOpenMethod.IN_APP -> if (entry.hasPublishedNovel) onOpenLocalReader(entry) else onOpenLocalIllust(entry)
                ExportOpenMethod.SYSTEM -> if (!openWithSystemApp(context, entry)) showOpenFailed()
                ExportOpenMethod.NONE -> if (entry.targetType == "novel") onOpenNovel(entry.targetId) else onOpenIllust(entry.targetId)
            }
        },
    ) { entry, badge, format, open -> DownloadCard(entry, badge, format, open) }
}

private fun BatchDownloadEntity.progress() = BatchProgress(
    id = id,
    targetUserId = targetUserId,
    targetUserName = targetUserName,
    targetUserAvatarUrl = targetUserAvatarUrl,
    unmeteredOnly = BatchDownloadSpec.fromJson(configJson)?.unmeteredOnly != false,
    status = BatchStage.entries.firstOrNull { it.name.equals(status, ignoreCase = true) } ?: BatchStage.FAILED,
    discoveredCount = discoveredCount,
    completedCount = completedCount,
    skippedCount = skippedCount,
    failedCount = failedCount,
    currentItemTitle = currentItemTitle,
    lastErrorCode = BatchIssue.entries.firstOrNull { it.name == lastErrorCode },
)
