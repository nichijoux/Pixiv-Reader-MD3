package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.network.update.AppReleaseAsset
import com.pixiv.reader.core.network.update.AppUpdateVersion
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.ui.component.text.ChangelogMarkdownText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*
import kotlin.math.roundToInt

sealed interface UpdatePrompt {
    data class Idle(val asset: AppReleaseAsset?) : UpdatePrompt
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long, val progress: Float?) : UpdatePrompt
    data class Ready(val awaitingPermission: Boolean, val launchFailed: Boolean, val install: () -> Unit) : UpdatePrompt
    data class Failed(val message: String) : UpdatePrompt
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateReleaseContent(
    release: AppRelease,
    currentVersion: String,
    history: List<ReleaseNote>?,
    title: String,
    dismissText: String,
    state: UpdatePrompt,
    formatSize: (Long) -> String,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dialogVariant: ConfirmDialogVariant
    val primaryText: String
    val onPrimary: () -> Unit
    val secondaryText: String
    val onSecondary: () -> Unit

    when (state) {
        is UpdatePrompt.Downloading -> {
            // 下载中允许点“后台下载”或遮罩隐藏弹窗不中断下载，主按钮提供明确“取消下载”
            dialogVariant = ConfirmDialogVariant.DANGER
            primaryText = stringResource(Res.string.update_action_cancel_download)
            onPrimary = onCancelDownload
            secondaryText = stringResource(Res.string.update_action_background)
            onSecondary = onDismiss
        }

        is UpdatePrompt.Ready -> {
            dialogVariant = ConfirmDialogVariant.WARNING
            primaryText = stringResource(Res.string.update_action_install_now)
            onPrimary = state.install
            secondaryText = dismissText
            onSecondary = onDismiss
        }

        is UpdatePrompt.Failed -> {
            dialogVariant = ConfirmDialogVariant.WARNING
            primaryText = stringResource(Res.string.retry)
            onPrimary = onStartDownload
            secondaryText = dismissText
            onSecondary = onDismiss
        }

        is UpdatePrompt.Idle -> {
            dialogVariant = ConfirmDialogVariant.WARNING
            if (state.asset != null) {
                primaryText = stringResource(Res.string.update_action_download_now)
                onPrimary = onStartDownload
            } else {
                primaryText = stringResource(Res.string.update_action_open_browser)
                onPrimary = {
                    onOpenBrowser()
                    onDismiss()
                }
            }
            secondaryText = dismissText
            onSecondary = onDismiss
        }
    }

    ConfirmDialog(
        title = title,
        confirmText = primaryText,
        onConfirm = onPrimary,
        onDismiss = onSecondary,
        variant = dialogVariant,
        icon = Icons.Filled.SystemUpdate,
        accent = SettingAccentBlue,
        dismissText = secondaryText,
        maxWidth = 400.dp,
        reserveActionSpace = true,
        bodyContent = {
            if (release.isPrerelease) {
                val preAccent = resolveAccent(SettingAccentAmber)
                val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                Text(
                    text = stringResource(Res.string.update_prerelease_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = preAccent,
                    modifier = Modifier
                        .clip(AppShapes.pill)
                        .background(preAccent.copy(alpha = if (dark) 0.18f else 0.12f))
                        .padding(horizontal = Spacing.smPlus, vertical = Spacing.xxs),
                )
                Spacer(Modifier.height(Spacing.sm))
            }
            val entries = history.orEmpty()
            val notesModifier = Modifier.weight(1f, fill = false).heightIn(max = 300.dp)
            if (entries.size > 1) {
                ReleaseHistoryList(entries, modifier = notesModifier, fromVersion = currentVersion)
            } else {
                val body = release.body.ifBlank { entries.firstOrNull()?.notes.orEmpty() }
                if (body.isNotBlank()) {
                    Column(modifier = notesModifier.verticalScroll(rememberScrollState())) {
                        if (!release.isPrerelease && AppUpdateVersion.isPrereleaseTag(currentVersion)) {
                            StableReleaseNotice()
                        }
                        ChangelogMarkdownText(body)
                    }
                }
            }
            when (state) {
                is UpdatePrompt.Idle -> {
                    if (state.asset != null && state.asset.sizeBytes > 0L) {
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = stringResource(
                                Res.string.update_package_info,
                                state.asset.name,
                                formatSize(state.asset.sizeBytes),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is UpdatePrompt.Downloading -> {
                    Spacer(Modifier.height(Spacing.md))
                    val progress = state.progress
                    if (progress != null) {
                        LinearWavyProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = stringResource(
                                Res.string.update_downloading_progress,
                                formatSize(state.downloadedBytes),
                                formatSize(state.totalBytes),
                                (progress * 100f).roundToInt().coerceIn(0, 100),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = stringResource(Res.string.update_downloading),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is UpdatePrompt.Ready -> {
                    Spacer(Modifier.height(Spacing.md))
                    val statusText = when {
                        state.awaitingPermission -> stringResource(Res.string.update_permission_required)
                        state.launchFailed -> stringResource(Res.string.update_install_failed)
                        else -> stringResource(Res.string.update_ready_to_install)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.launchFailed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                    if (state.launchFailed) {
                        TextButton(
                            onClick = {
                                onOpenBrowser()
                                onDismiss()
                            },
                            modifier = Modifier.padding(top = Spacing.xs),
                        ) {
                            Text(text = stringResource(Res.string.update_action_open_browser))
                        }
                    }
                }

                is UpdatePrompt.Failed -> {
                    Spacer(Modifier.height(Spacing.md))
                    val errorText = if (state.message.isNotBlank()) {
                        stringResource(Res.string.update_download_failed, state.message)
                    } else {
                        stringResource(Res.string.update_download_failed_short)
                    }
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(
                        onClick = {
                            onOpenBrowser()
                            onDismiss()
                        },
                        modifier = Modifier.padding(top = Spacing.xs),
                    ) {
                        Text(text = stringResource(Res.string.update_action_open_browser))
                    }
                }
            }
        },
    )
}
