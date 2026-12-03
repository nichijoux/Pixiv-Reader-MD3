package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.network.download.BatchDownloadSpec
import com.pixiv.reader.core.ui.component.card.StatusPill
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R

/** 下载管理页顶部的批量下载状态卡片列表：展示扫描/下载/等待/暂停/失败进度与精确控制。 */
@Composable
internal fun BatchDownloadBannerList(
    batches: List<BatchDownloadEntity>,
    onCancel: (Long) -> Unit,
    onRetryFailed: (Long) -> Unit,
    onResumePaused: (Long) -> Unit,
    onDismiss: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (batches.isEmpty()) return
    // 全部活跃批次必须始终可见可取消，仅对已终结历史卡片限制最多展示 3 条
    val activeBatches = batches.filter { it.isActive }
    val recentTerminal = batches.filterNot { it.isActive }.take(3)
    val displayed = activeBatches + recentTerminal
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md, vertical = Spacing.xsPlus),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        displayed.forEach { batch ->
            BatchDownloadBannerCard(
                batch = batch,
                onCancel = { onCancel(batch.id) },
                onRetryFailed = { onRetryFailed(batch.id) },
                onResumePaused = { onResumePaused(batch.id) },
                onDismiss = { onDismiss(batch.id) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BatchDownloadBannerCard(
    batch: BatchDownloadEntity,
    onCancel: () -> Unit,
    onRetryFailed: () -> Unit,
    onResumePaused: () -> Unit,
    onDismiss: () -> Unit,
) {
    val statusColor = batchStatusColor(batch)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                UserAvatar(
                    name = batch.targetUserName,
                    avatarUrl = batch.targetUserAvatarUrl,
                    modifier = Modifier.size(Sizes.s36),
                )
                Text(
                    text = stringResource(R.string.batch_card_title, batch.targetUserName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = Spacing.smPlus),
                )
                StatusPill(
                    text = batchStatusLabel(batch),
                    container = statusColor.copy(alpha = pillAlpha),
                    content = statusColor,
                    style = MaterialTheme.typography.labelSmall,
                )
            }

            if (batch.isActive && batch.status != BatchDownloadEntity.STATUS_PAUSED_AUTH) {
                if (batch.status == BatchDownloadEntity.STATUS_RUNNING && batch.discoveredCount > 0) {
                    val fraction = (batch.processedCount.toFloat() / batch.discoveredCount.toFloat())
                        .coerceIn(0f, 1f)
                    LinearWavyProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            Text(
                text = batchProgressDetail(batch),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            batch.currentItemTitle?.takeIf { it.isNotBlank() && batch.status == BatchDownloadEntity.STATUS_RUNNING }
                ?.let { currentTitle ->
                    Text(
                        text = stringResource(R.string.batch_card_current_item, currentTitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (batch.status) {
                    BatchDownloadEntity.STATUS_PAUSED_AUTH -> {
                        TextButton(onClick = onCancel, shape = AppShapes.pill) {
                            Text(stringResource(R.string.me_cancel))
                        }
                        Spacer(Modifier.width(Spacing.xs))
                        TextButton(onClick = onResumePaused, shape = AppShapes.pill) {
                            Text(stringResource(R.string.batch_action_resume))
                        }
                    }
                    BatchDownloadEntity.STATUS_PARTIAL_FAILED -> {
                        TextButton(onClick = onDismiss, shape = AppShapes.pill) {
                            Text(stringResource(R.string.batch_action_dismiss))
                        }
                        Spacer(Modifier.width(Spacing.xs))
                        TextButton(onClick = onRetryFailed, shape = AppShapes.pill) {
                            Text(stringResource(R.string.batch_action_retry_failed, batch.failedCount))
                        }
                    }
                    BatchDownloadEntity.STATUS_FAILED -> {
                        TextButton(onClick = onDismiss, shape = AppShapes.pill) {
                            Text(stringResource(R.string.batch_action_dismiss))
                        }
                        Spacer(Modifier.width(Spacing.xs))
                        TextButton(onClick = onRetryFailed, shape = AppShapes.pill) {
                            Text(
                                if (batch.failedCount > 0) {
                                    stringResource(R.string.batch_action_retry_failed, batch.failedCount)
                                } else {
                                    stringResource(R.string.batch_action_retry)
                                },
                            )
                        }
                    }
                    BatchDownloadEntity.STATUS_DONE,
                    BatchDownloadEntity.STATUS_CANCELLED,
                    -> {
                        TextButton(onClick = onDismiss, shape = AppShapes.pill) {
                            Text(stringResource(R.string.batch_action_dismiss))
                        }
                    }
                    else -> {
                        TextButton(onClick = onCancel, shape = AppShapes.pill) {
                            Text(stringResource(R.string.batch_action_cancel_batch))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun batchStatusLabel(batch: BatchDownloadEntity): String = when (batch.status) {
    BatchDownloadEntity.STATUS_QUEUED -> stringResource(R.string.batch_status_queued)
    BatchDownloadEntity.STATUS_WAITING_NETWORK -> {
        val unmeteredOnly = BatchDownloadSpec.fromJson(batch.configJson)?.unmeteredOnly != false
        if (unmeteredOnly) {
            stringResource(R.string.batch_status_waiting_network)
        } else {
            stringResource(R.string.batch_status_waiting_any_network)
        }
    }
    BatchDownloadEntity.STATUS_SCANNING -> stringResource(R.string.batch_status_scanning)
    BatchDownloadEntity.STATUS_RUNNING -> stringResource(R.string.batch_status_running)
    BatchDownloadEntity.STATUS_WAITING_RETRY -> {
        if (batch.lastErrorCode == BatchDownloadEntity.ERROR_RATE_LIMITED) {
            stringResource(R.string.batch_status_rate_limited)
        } else {
            stringResource(R.string.batch_status_waiting_retry)
        }
    }
    BatchDownloadEntity.STATUS_PAUSED_AUTH -> stringResource(R.string.batch_status_paused_auth)
    BatchDownloadEntity.STATUS_DONE -> stringResource(R.string.batch_status_done)
    BatchDownloadEntity.STATUS_PARTIAL_FAILED -> stringResource(R.string.batch_status_partial_failed)
    BatchDownloadEntity.STATUS_CANCELLED -> stringResource(R.string.batch_status_cancelled)
    BatchDownloadEntity.STATUS_FAILED -> when (batch.lastErrorCode) {
        BatchDownloadEntity.ERROR_DISK_LOW -> stringResource(R.string.batch_error_disk_low)
        BatchDownloadEntity.ERROR_SAF_REVOKED -> stringResource(R.string.batch_error_saf_revoked)
        BatchDownloadEntity.ERROR_SCAN_STALLED -> stringResource(R.string.batch_error_scan_stalled)
        else -> stringResource(R.string.batch_status_failed)
    }
    else -> batch.status
}

@Composable
private fun batchStatusColor(batch: BatchDownloadEntity) = when (batch.status) {
    BatchDownloadEntity.STATUS_FAILED,
    BatchDownloadEntity.STATUS_PAUSED_AUTH,
    -> MaterialTheme.colorScheme.error
    BatchDownloadEntity.STATUS_PARTIAL_FAILED,
    BatchDownloadEntity.STATUS_WAITING_RETRY,
    -> MaterialTheme.colorScheme.tertiary
    BatchDownloadEntity.STATUS_RUNNING,
    BatchDownloadEntity.STATUS_SCANNING,
    -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun batchProgressDetail(batch: BatchDownloadEntity): String = when (batch.status) {
    BatchDownloadEntity.STATUS_SCANNING ->
        stringResource(R.string.batch_card_scanning_count, batch.discoveredCount)
    else -> stringResource(
        R.string.batch_card_counts,
        batch.completedCount,
        batch.discoveredCount,
        batch.skippedCount,
        batch.failedCount,
    )
}
