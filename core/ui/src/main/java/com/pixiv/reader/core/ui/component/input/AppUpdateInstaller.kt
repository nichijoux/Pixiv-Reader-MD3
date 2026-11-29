package com.pixiv.reader.core.ui.component.input

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

enum class ApkInstallLaunchResult {
    LAUNCHED,
    NEED_PERMISSION,
    FAILED,
}

/**
 * 通过 [FileProvider] 唤起系统安装器安装已下载的 APK；
 * 未授予「安装未知应用」权限时先跳转本应用的系统授权页，由调用方在回到前台后自动续装。
 */
fun launchApkInstall(context: Context, apkFile: File): ApkInstallLaunchResult {
    if (!apkFile.isFile || apkFile.length() <= 0L) return ApkInstallLaunchResult.FAILED
    if (!context.packageManager.canRequestPackageInstalls()) {
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { context.startActivity(settingsIntent) }.isSuccess) {
            ApkInstallLaunchResult.NEED_PERMISSION
        } else {
            ApkInstallLaunchResult.FAILED
        }
    }
    return runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        ApkInstallLaunchResult.LAUNCHED
    }.getOrDefault(ApkInstallLaunchResult.FAILED)
}
