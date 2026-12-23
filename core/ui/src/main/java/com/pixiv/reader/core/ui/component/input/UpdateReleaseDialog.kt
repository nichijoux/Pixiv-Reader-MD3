package com.pixiv.reader.core.ui.component.input

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.network.update.UpdateDownloadState
import com.pixiv.reader.core.network.update.selectApkAsset
import java.io.File
import java.util.Locale

/**
 * 版本更新弹窗（启动自动检查与「我的」页手动检查共用）：
 * 优先应用内按设备 ABI 下载 APK 并唤起系统安装器（含未知来源授权返回后自动续装）；
 * 无可用 APK 或下载失败时提供浏览器下载回退，避免用户卡死。
 */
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

    UpdateReleaseContent(
        release = release,
        currentVersion = currentVersion,
        history = history,
        title = title,
        dismissText = dismissText,
        state = when (effectiveState) {
            UpdateDownloadState.Idle -> UpdatePrompt.Idle(matchedAsset)
            is UpdateDownloadState.Downloading -> UpdatePrompt.Downloading(
                effectiveState.downloadedBytes, effectiveState.totalBytes, effectiveState.progress,
            )
            is UpdateDownloadState.ReadyToInstall -> UpdatePrompt.Ready(
                awaitingInstallPermission, installLaunchFailed,
            ) { triggerInstall(effectiveState.apkFile) }
            is UpdateDownloadState.Failed -> UpdatePrompt.Failed(effectiveState.message)
        },
        formatSize = ::formatUpdateSize,
        onStartDownload = onStartDownload,
        onCancelDownload = onCancelDownload,
        onOpenBrowser = onOpenBrowser,
        onDismiss = onDismiss,
    )
}

private fun formatUpdateSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}
