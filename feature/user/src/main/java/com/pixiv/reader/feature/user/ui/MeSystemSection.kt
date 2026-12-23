package com.pixiv.reader.feature.user.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.StorageUsage
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 选择器直接定位到 Download：Android 11+ 禁止授权存储卷根目录（会弹隐私提示拦下选择）。
 */
private val DOWNLOAD_DOCUMENT_URI = Uri.parse(
    "content://com.android.externalstorage.documents/document/primary%3ADownload",
)

@Composable
internal fun rememberExportDirName(novelExportDir: String): String {
    val context = LocalContext.current
    val defaultDir = stringResource(R.string.me_export_dir_default)
    return remember(novelExportDir, defaultDir) {
        if (novelExportDir.isBlank()) {
            defaultDir
        } else {
            androidx.documentfile.provider.DocumentFile.fromTreeUri(context, Uri.parse(novelExportDir))?.name
                ?.takeIf { it.isNotBlank() }
                ?: defaultDir
        }
    }
}

@Composable
internal fun MeSystemSection(
    novelExportDir: String,
    storage: LoadState<StorageUsage>,
    storageRefreshing: Boolean,
    cacheSize: String,
    imageCacheLimit: ImageCacheLimit,
    illustFolderByAuthor: Boolean,
    illustFileNameTemplate: String,
    novelFileNameTemplate: String,
    onPickExportDir: (Uri) -> Unit,
    onResetExportDir: () -> Unit,
    onSetIllustFolderByAuthor: (Boolean) -> Unit,
    onOpenIllustFileNameTemplate: () -> Unit,
    onOpenFileNameTemplate: () -> Unit,
    onRefreshStorage: () -> Unit,
    onCleanUnused: (StorageUsage) -> Unit,
    onSetImageCacheLimit: (ImageCacheLimit) -> Unit,
    onClearCache: () -> Unit,
    backupBusy: Boolean = false,
    onExportBackup: (Uri) -> Unit = {},
    onRequestImportBackup: (Uri) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationStatus by remember { mutableStateOf(readNotificationStatus(context)) }
    // 从系统通知/实况权限页返回时自动刷新状态文案
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationStatus = readNotificationStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationStatus = readNotificationStatus(context)
        if (!granted) {
            openNotificationSettings(context)
        }
    }
    val exportDirLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onPickExportDir(uri)
    }
    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) onExportBackup(uri)
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onRequestImportBackup(uri)
    }
    val exportDirName = rememberExportDirName(novelExportDir)
    val (notificationsEnabled, liveUpdatesEnabled) = notificationStatus
    val notificationSubtitle = when {
        !notificationsEnabled -> stringResource(R.string.me_download_notif_disabled)
        liveUpdatesEnabled -> stringResource(R.string.me_download_notif_live_enabled)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA ->
            stringResource(R.string.me_download_notif_live_disabled)
        else -> stringResource(R.string.me_download_notif_enabled)
    }

    MeSystemLayout(
        exportDirName = exportDirName,
        hasCustomDir = novelExportDir.isNotBlank(),
        storage = storage,
        storageRefreshing = storageRefreshing,
        cacheSize = cacheSize,
        imageCacheLimit = imageCacheLimit,
        illustFolderByAuthor = illustFolderByAuthor,
        illustFileNameTemplate = illustFileNameTemplate,
        novelFileNameTemplate = novelFileNameTemplate,
        // 避免从存储根进入时被系统「保护隐私」限制拦截。
        onPickExportDir = { exportDirLauncher.launch(DOWNLOAD_DOCUMENT_URI) },
        onResetExportDir = onResetExportDir,
        onSetIllustFolderByAuthor = onSetIllustFolderByAuthor,
        onOpenIllustFileNameTemplate = onOpenIllustFileNameTemplate,
        onOpenFileNameTemplate = onOpenFileNameTemplate,
        onRefreshStorage = onRefreshStorage,
        onCleanUnused = onCleanUnused,
        onSetImageCacheLimit = onSetImageCacheLimit,
        onClearCache = onClearCache,
        backupBusy = backupBusy,
        onExportBackup = {
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            exportBackupLauncher.launch("pixiv_reader_backup_$stamp.json")
        },
        onRequestImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
        notificationSubtitle = notificationSubtitle,
        onManageNotifications = {
            val permission = missingNotificationPermission(context)
            if (permission != null) {
                notificationPermissionLauncher.launch(permission)
            } else {
                openNotificationSettings(context, promoted = notificationsEnabled && !liveUpdatesEnabled)
            }
        },
    )
}

private fun missingNotificationPermission(context: Context): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return Manifest.permission.POST_NOTIFICATIONS.takeIf {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }
}

private fun readNotificationStatus(context: Context): Pair<Boolean, Boolean> {
    val compat = NotificationManagerCompat.from(context)
    val enabled = missingNotificationPermission(context) == null && compat.areNotificationsEnabled()
    val liveEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
        enabled && compat.canPostPromotedNotifications()
    return enabled to liveEnabled
}

/** ROM 可能未实现实况通知开关页，启动失败就回退到普通通知管理页。 */
private fun openNotificationSettings(context: Context, promoted: Boolean = false) {
    fun open(action: String) = runCatching {
        context.startActivity(Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }.isSuccess

    if (promoted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
        if (open(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)) return
    }
    open(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
}
