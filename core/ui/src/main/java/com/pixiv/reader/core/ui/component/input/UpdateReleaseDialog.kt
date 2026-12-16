package com.pixiv.reader.core.ui.component.input

import android.os.Build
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.network.update.AppUpdateVersion
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.network.update.UpdateDownloadState
import com.pixiv.reader.core.network.update.selectApkAsset
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.text.ChangelogMarkdownText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 版本更新弹窗（启动自动检查与「我的」页手动检查共用）：
 * 优先应用内按设备 ABI 下载 APK 并唤起系统安装器（含未知来源授权返回后自动续装）；
 * 无可用 APK 或下载失败时提供浏览器下载回退，避免用户卡死。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateReleaseDialog(
    release: AppRelease,
    currentVersion: String,
    fetchHistory: suspend (AppRelease, String) -> List<ReleaseNote>?,
    title: String,
    dismissText: String,
    downloadState: UpdateDownloadState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val matchedAsset = remember(release) {
        selectApkAsset(release.assets, Build.SUPPORTED_ABIS.toList())
    }
    var history by remember(release, currentVersion) { mutableStateOf<List<ReleaseNote>?>(null) }
    LaunchedEffect(release, currentVersion) {
        history = fetchHistory(release, currentVersion)
    }
    // 仅响应当前弹窗对应版本的下载状态，避免历史版本状态串台
    val effectiveState = when (downloadState) {
        is UpdateDownloadState.Downloading ->
            if (downloadState.tagName == release.tagName) downloadState else UpdateDownloadState.Idle
        is UpdateDownloadState.ReadyToInstall ->
            if (downloadState.tagName == release.tagName) downloadState else UpdateDownloadState.Idle
        is UpdateDownloadState.Failed ->
            if (downloadState.tagName == release.tagName) downloadState else UpdateDownloadState.Idle
        UpdateDownloadState.Idle -> UpdateDownloadState.Idle
    }

    var awaitingInstallPermission by remember(release.tagName) { mutableStateOf(false) }
    var installLaunchFailed by remember(release.tagName) { mutableStateOf(false) }
    var autoLaunchedApkPath by remember(release.tagName) { mutableStateOf<String?>(null) }

    fun triggerInstall(apkFile: File) {
        when (launchApkInstall(context, apkFile)) {
            ApkInstallLaunchResult.LAUNCHED -> {
                awaitingInstallPermission = false
                installLaunchFailed = false
            }
            ApkInstallLaunchResult.NEED_PERMISSION -> {
                awaitingInstallPermission = true
                installLaunchFailed = false
            }
            ApkInstallLaunchResult.FAILED -> {
                awaitingInstallPermission = false
                installLaunchFailed = true
            }
        }
    }

    // 下载刚完成时自动唤起安装器（同一文件只自动唤起一次，用户取消系统安装后仍可手动点“立即安装”）
    LaunchedEffect(effectiveState) {
        if (effectiveState is UpdateDownloadState.ReadyToInstall &&
            autoLaunchedApkPath != effectiveState.apkFile.absolutePath
        ) {
            autoLaunchedApkPath = effectiveState.apkFile.absolutePath
            triggerInstall(effectiveState.apkFile)
        }
    }

    // 跳转系统“安装未知应用”授权页返回前台后，若已授权则自动继续安装
    DisposableEffect(lifecycleOwner, awaitingInstallPermission, effectiveState) {
        if (!awaitingInstallPermission || effectiveState !is UpdateDownloadState.ReadyToInstall) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                context.packageManager.canRequestPackageInstalls()
            ) {
                awaitingInstallPermission = false
                triggerInstall(effectiveState.apkFile)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val dialogVariant: ConfirmDialogVariant
    val primaryText: String
    val onPrimary: () -> Unit
    val secondaryText: String
    val onSecondary: () -> Unit

    when (effectiveState) {
        is UpdateDownloadState.Downloading -> {
            // 下载中允许点“后台下载”或遮罩隐藏弹窗不中断下载，主按钮提供明确“取消下载”
            dialogVariant = ConfirmDialogVariant.DANGER
            primaryText = stringResource(R.string.update_action_cancel_download)
            onPrimary = onCancelDownload
            secondaryText = stringResource(R.string.update_action_background)
            onSecondary = onDismiss
        }

        is UpdateDownloadState.ReadyToInstall -> {
            dialogVariant = ConfirmDialogVariant.WARNING
            primaryText = stringResource(R.string.update_action_install_now)
            onPrimary = { triggerInstall(effectiveState.apkFile) }
            secondaryText = dismissText
            onSecondary = onDismiss
        }

        is UpdateDownloadState.Failed -> {
            dialogVariant = ConfirmDialogVariant.WARNING
            primaryText = stringResource(R.string.retry)
            onPrimary = onStartDownload
            secondaryText = dismissText
            onSecondary = onDismiss
        }

        UpdateDownloadState.Idle -> {
            dialogVariant = ConfirmDialogVariant.WARNING
            if (matchedAsset != null) {
                primaryText = stringResource(R.string.update_action_download_now)
                onPrimary = onStartDownload
            } else {
                primaryText = stringResource(R.string.update_action_open_browser)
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
                    text = stringResource(R.string.update_prerelease_badge),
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
            when (effectiveState) {
                UpdateDownloadState.Idle -> {
                    if (matchedAsset != null && matchedAsset.sizeBytes > 0L) {
                        Spacer(Modifier.height(Spacing.md))
                        Text(
                            text = stringResource(
                                R.string.update_package_info,
                                matchedAsset.name,
                                formatUpdateSize(matchedAsset.sizeBytes),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is UpdateDownloadState.Downloading -> {
                    Spacer(Modifier.height(Spacing.md))
                    val progress = effectiveState.progress
                    if (progress != null) {
                        LinearWavyProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = stringResource(
                                R.string.update_downloading_progress,
                                formatUpdateSize(effectiveState.downloadedBytes),
                                formatUpdateSize(effectiveState.totalBytes),
                                (progress * 100f).roundToInt().coerceIn(0, 100),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            text = stringResource(R.string.update_downloading),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                is UpdateDownloadState.ReadyToInstall -> {
                    Spacer(Modifier.height(Spacing.md))
                    val statusText = when {
                        awaitingInstallPermission -> stringResource(R.string.update_permission_required)
                        installLaunchFailed -> stringResource(R.string.update_install_failed)
                        else -> stringResource(R.string.update_ready_to_install)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (installLaunchFailed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                    if (installLaunchFailed) {
                        TextButton(
                            onClick = {
                                onOpenBrowser()
                                onDismiss()
                            },
                            modifier = Modifier.padding(top = Spacing.xs),
                        ) {
                            Text(text = stringResource(R.string.update_action_open_browser))
                        }
                    }
                }

                is UpdateDownloadState.Failed -> {
                    Spacer(Modifier.height(Spacing.md))
                    val errorText = if (effectiveState.message.isNotBlank()) {
                        stringResource(R.string.update_download_failed, effectiveState.message)
                    } else {
                        stringResource(R.string.update_download_failed_short)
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
                        Text(text = stringResource(R.string.update_action_open_browser))
                    }
                }
            }
        },
    )
}

private fun formatUpdateSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}
