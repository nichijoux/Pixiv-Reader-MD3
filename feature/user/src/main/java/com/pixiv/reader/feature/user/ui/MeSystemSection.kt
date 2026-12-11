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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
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
    return remember(novelExportDir) {
        if (novelExportDir.isBlank()) {
            context.getString(R.string.me_export_dir_default)
        } else {
            androidx.documentfile.provider.DocumentFile.fromTreeUri(context, Uri.parse(novelExportDir))?.name
                ?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.me_export_dir_default)
        }
    }
}

@Composable
internal fun MeSystemSection(
    novelExportDir: String,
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
        Build.VERSION.SDK_INT >= 36 && liveUpdatesEnabled ->
            stringResource(R.string.me_download_notif_live_enabled)
        Build.VERSION.SDK_INT >= 36 ->
            stringResource(R.string.me_download_notif_live_disabled)
        else -> stringResource(R.string.me_download_notif_enabled)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(R.string.me_settings_group_download_files),
            icon = Icons.Filled.FolderOpen,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            MeRow(
                icon = Icons.Filled.FolderOpen,
                title = stringResource(R.string.me_export_dir),
                subtitle = stringResource(R.string.me_export_dir_value, exportDirName),
                subtitleMaxLines = 1,
                accent = SettingAccentBlue,
                trailing = {
                    if (novelExportDir.isNotBlank()) {
                        TextButton(onClick = onResetExportDir) {
                            Text(stringResource(R.string.me_export_dir_reset))
                        }
                    } else {
                        MeArrowTrailing()
                    }
                },
                // 避免从存储根进入时被系统「保护隐私」限制拦截
                onClick = { exportDirLauncher.launch(DOWNLOAD_DOCUMENT_URI) },
            )
            MeSwitchRow(
                icon = Icons.Filled.FolderCopy,
                title = stringResource(R.string.me_illust_folder_by_author),
                subtitle = stringResource(R.string.me_illust_folder_by_author_desc),
                checked = illustFolderByAuthor,
                accent = SettingAccentBlue,
                onCheckedChange = onSetIllustFolderByAuthor,
            )
            MeRow(
                icon = Icons.Filled.Image,
                title = stringResource(R.string.me_illust_file_name_template),
                subtitle = illustFileNameTemplate,
                subtitleMaxLines = 1,
                accent = SettingAccentOrange,
                trailing = { MeArrowTrailing() },
                onClick = onOpenIllustFileNameTemplate,
            )
            MeRow(
                icon = Icons.Filled.Description,
                title = stringResource(R.string.me_novel_file_name_template),
                subtitle = novelFileNameTemplate,
                subtitleMaxLines = 1,
                accent = SettingAccentOrange,
                trailing = { MeArrowTrailing() },
                onClick = onOpenFileNameTemplate,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_notif_cache),
            icon = Icons.Filled.NotificationsActive,
            accent = SettingAccentTeal,
        )
        MeGroupCard {
            MeRow(
                icon = Icons.Filled.NotificationsActive,
                title = stringResource(R.string.me_download_notifications),
                subtitle = notificationSubtitle,
                subtitleMaxLines = 1,
                accent = SettingAccentTeal,
                trailing = { MeArrowTrailing() },
                onClick = {
                    val postGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                    when {
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !postGranted ->
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        !notificationsEnabled ->
                            openNotificationSettings(context)
                        Build.VERSION.SDK_INT >= 36 && !liveUpdatesEnabled ->
                            openPromotedNotificationSettings(context)
                        else ->
                            openNotificationSettings(context)
                    }
                },
            )
            val cacheLimitOptions = listOf(
                ImageCacheLimit.MB_256 to R.string.me_cache_limit_256mb,
                ImageCacheLimit.MB_512 to R.string.me_cache_limit_512mb,
                ImageCacheLimit.GB_1 to R.string.me_cache_limit_1gb,
                ImageCacheLimit.GB_2 to R.string.me_cache_limit_2gb,
            )
            MeDropdownRow(
                icon = Icons.Filled.Storage,
                title = stringResource(R.string.me_cache_limit),
                currentValue = stringResource(cacheLimitOptions.first { it.first == imageCacheLimit }.second),
                options = cacheLimitOptions,
                accent = SettingAccentBlue,
                onSelect = onSetImageCacheLimit,
            )
            MeRow(
                icon = Icons.Filled.DeleteSweep,
                title = stringResource(R.string.me_clear_cache),
                subtitle = stringResource(R.string.me_cache_size, cacheSize),
                subtitleMaxLines = 1,
                accent = SettingAccentAmber,
                trailing = {
                    TextButton(onClick = onClearCache) {
                        Text(stringResource(R.string.me_clear), color = MaterialTheme.colorScheme.error)
                    }
                },
                onClick = onClearCache,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_backup),
            icon = Icons.Filled.Backup,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            MeRow(
                icon = Icons.Filled.UploadFile,
                title = stringResource(R.string.me_backup_export),
                subtitle = stringResource(R.string.me_backup_export_desc),
                accent = SettingAccentGreen,
                trailing = { MeArrowTrailing() },
                onClick = if (backupBusy) {
                    null
                } else {
                    {
                        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
                        exportBackupLauncher.launch("pixiv_reader_backup_$stamp.json")
                    }
                },
            )
            MeRow(
                icon = Icons.Filled.DownloadForOffline,
                title = stringResource(R.string.me_backup_import),
                subtitle = stringResource(R.string.me_backup_import_desc),
                accent = SettingAccentBlue,
                trailing = { MeArrowTrailing() },
                onClick = if (backupBusy) {
                    null
                } else {
                    { importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                },
            )
        }
    }
}

private fun readNotificationStatus(context: Context): Pair<Boolean, Boolean> {
    val postGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    val compat = NotificationManagerCompat.from(context)
    val enabled = postGranted && compat.areNotificationsEnabled()
    val liveEnabled = enabled && Build.VERSION.SDK_INT >= 36 && compat.canPostPromotedNotifications()
    return enabled to liveEnabled
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    runCatching { context.startActivity(intent) }
}

/** ROM 可能未实现实况通知开关页，启动失败就回退到普通通知管理页。 */
private fun openPromotedNotificationSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= 36) {
        val promoIntent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        if (runCatching { context.startActivity(promoIntent) }.isSuccess) return
    }
    openNotificationSettings(context)
}
