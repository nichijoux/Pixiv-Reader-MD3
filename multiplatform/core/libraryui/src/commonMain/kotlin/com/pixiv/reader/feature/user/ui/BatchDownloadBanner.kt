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
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.ui.component.card.StatusPill
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/** 下载管理页顶部的批量下载状态卡片列表：展示扫描/下载/等待/暂停/失败进度与精确控制。 */
@Composable
fun BatchDownloadBannerList(
    batches: List<BatchProgress>,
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
    batch: BatchProgress,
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
                    text = stringResource(Res.string.batch_card_title, batch.targetUserName),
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

            if (batch.isActive && batch.status != BatchStage.PAUSED_AUTH) {
                if (batch.status == BatchStage.RUNNING && batch.discoveredCount > 0) {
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

            batch.currentItemTitle?.takeIf { it.isNotBlank() && batch.status == BatchStage.RUNNING }
                ?.let { currentTitle ->
                    Text(
                        text = currentTitle,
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
                    BatchStage.PAUSED_AUTH -> {
                        TextButton(onClick = onCancel, shape = AppShapes.pill) {
                            Text(stringResource(Res.string.user_action_cancel))
                        }
                        Spacer(Modifier.width(Spacing.xs))
                        TextButton(onClick = onResumePaused, shape = AppShapes.pill) {
                            Text(stringResource(Res.string.batch_action_resume))
                        }
                    }
                    BatchStage.PARTIAL_FAILED -> {
                        TextButton(onClick = onDismiss, shape = AppShapes.pill) {
                            Text(stringResource(Res.string.batch_action_dismiss))
                        }
                        Spacer(Modifier.width(Spacing.xs))
                        TextButton(onClick = onRetryFailed, shape = AppShapes.pill) {
                            Text(stringResource(Res.string.batch_action_retry_failed, batch.failedCount))
                        }
                    }
                    BatchStage.FAILED -> {
                        TextButton(onClick = onDismiss, shape = AppShapes.pill) {
                            Text(stringResource(Res.string.batch_action_dismiss))
                        }
                        Spacer(Modifier.width(Spacing.xs))
                        TextButton(onClick = onRetryFailed, shape = AppShapes.pill) {
                            Text(
                                if (batch.failedCount > 0) {
                                    stringResource(Res.string.batch_action_retry_failed, batch.failedCount)
                                } else {
                                    stringResource(Res.string.downloads_retry)
                                },
                            )
                        }
                    }
                    BatchStage.DONE,
                    BatchStage.CANCELLED,
                    -> {
                        TextButton(onClick = onDismiss, shape = AppShapes.pill) {
                            Text(stringResource(Res.string.batch_action_dismiss))
                        }
                    }
                    else -> {
                        TextButton(onClick = onCancel, shape = AppShapes.pill) {
                            Text(stringResource(Res.string.user_action_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun batchStatusLabel(batch: BatchProgress): String = when (batch.status) {
    BatchStage.QUEUED -> stringResource(Res.string.batch_status_queued)
    BatchStage.WAITING_NETWORK -> {
        if (batch.unmeteredOnly) {
            stringResource(Res.string.batch_status_waiting_network)
        } else {
            stringResource(Res.string.batch_status_waiting_any_network)
        }
    }
    BatchStage.SCANNING -> stringResource(Res.string.batch_status_scanning)
    BatchStage.RUNNING -> stringResource(Res.string.batch_status_running)
    BatchStage.WAITING_RETRY -> {
        if (batch.lastErrorCode == BatchIssue.RATE_LIMITED) {
            stringResource(Res.string.batch_status_rate_limited)
        } else {
            stringResource(Res.string.batch_status_waiting_retry)
        }
    }
    BatchStage.PAUSED_AUTH -> stringResource(Res.string.batch_status_paused_auth)
    BatchStage.DONE -> stringResource(Res.string.batch_status_done)
    BatchStage.PARTIAL_FAILED -> stringResource(Res.string.batch_status_partial_failed)
    BatchStage.CANCELLED -> stringResource(Res.string.batch_status_cancelled)
    BatchStage.FAILED -> when (batch.lastErrorCode) {
        BatchIssue.DISK_LOW -> stringResource(Res.string.batch_error_disk_low)
        BatchIssue.SAF_REVOKED -> stringResource(Res.string.batch_error_saf_revoked)
        BatchIssue.SCAN_STALLED -> stringResource(Res.string.batch_error_scan_stalled)
        else -> stringResource(Res.string.downloads_status_failed)
    }
}

@Composable
private fun batchStatusColor(batch: BatchProgress) = when (batch.status) {
    BatchStage.FAILED,
    BatchStage.PAUSED_AUTH,
    -> MaterialTheme.colorScheme.error
    BatchStage.PARTIAL_FAILED,
    BatchStage.WAITING_RETRY,
    -> MaterialTheme.colorScheme.tertiary
    BatchStage.RUNNING,
    BatchStage.SCANNING,
    -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun batchProgressDetail(batch: BatchProgress): String = when (batch.status) {
    BatchStage.SCANNING ->
        stringResource(Res.string.batch_card_scanning_count, batch.discoveredCount)
    else -> stringResource(
        Res.string.batch_card_counts,
        batch.completedCount,
        batch.discoveredCount,
        batch.skippedCount,
        batch.failedCount,
    )
}
