package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.UploadFile
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.model.StorageUsage
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun MeSystemLayout(
    exportDirName: String,
    hasCustomDir: Boolean,
    storage: LoadState<StorageUsage>,
    storageRefreshing: Boolean,
    cacheSize: String,
    imageCacheLimit: ImageCacheLimit,
    illustFolderByAuthor: Boolean,
    illustFileNameTemplate: String,
    novelFileNameTemplate: String,
    onPickExportDir: () -> Unit,
    onResetExportDir: () -> Unit,
    onSetIllustFolderByAuthor: (Boolean) -> Unit,
    onOpenIllustFileNameTemplate: () -> Unit,
    onOpenFileNameTemplate: () -> Unit,
    onRefreshStorage: () -> Unit,
    onCleanUnused: (StorageUsage) -> Unit,
    onSetImageCacheLimit: (ImageCacheLimit) -> Unit,
    onClearCache: () -> Unit,
    backupBusy: Boolean = false,
    onExportBackup: () -> Unit,
    onRequestImportBackup: () -> Unit,
    notificationSubtitle: String? = null,
    onManageNotifications: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_download_files),
            icon = Icons.Filled.FolderOpen,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            MeRow(
                icon = Icons.Filled.FolderOpen,
                title = stringResource(Res.string.me_export_dir),
                subtitle = stringResource(Res.string.me_export_dir_value, exportDirName),
                subtitleMaxLines = 1,
                accent = SettingAccentBlue,
                trailing = {
                    if (hasCustomDir) {
                        TextButton(onClick = onResetExportDir) {
                            Text(stringResource(Res.string.me_export_dir_reset))
                        }
                    } else {
                        MeArrowTrailing()
                    }
                },
                onClick = onPickExportDir,
            )
            MeSwitchRow(
                icon = Icons.Filled.FolderCopy,
                title = stringResource(Res.string.me_illust_folder_by_author),
                subtitle = stringResource(Res.string.me_illust_folder_by_author_desc),
                checked = illustFolderByAuthor,
                accent = SettingAccentBlue,
                onCheckedChange = onSetIllustFolderByAuthor,
            )
            MeRow(
                icon = Icons.Filled.Image,
                title = stringResource(Res.string.me_illust_file_name_template),
                subtitle = illustFileNameTemplate,
                subtitleMaxLines = 1,
                accent = SettingAccentOrange,
                trailing = { MeArrowTrailing() },
                onClick = onOpenIllustFileNameTemplate,
            )
            MeRow(
                icon = Icons.Filled.Description,
                title = stringResource(Res.string.me_novel_file_name_template),
                subtitle = novelFileNameTemplate,
                subtitleMaxLines = 1,
                accent = SettingAccentOrange,
                trailing = { MeArrowTrailing() },
                onClick = onOpenFileNameTemplate,
            )
            if (notificationSubtitle != null && onManageNotifications != null) {
                MeRow(
                    icon = Icons.Filled.NotificationsActive,
                    title = stringResource(Res.string.me_download_notifications),
                    subtitle = notificationSubtitle,
                    subtitleMaxLines = 1,
                    accent = SettingAccentTeal,
                    trailing = { MeArrowTrailing() },
                    onClick = onManageNotifications,
                )
            }
        }

        SectionSpacer()
        StorageOverview(
            state = storage,
            cacheSize = cacheSize,
            imageCacheLimit = imageCacheLimit,
            onRefresh = onRefreshStorage,
            onClearCache = onClearCache,
            onClean = onCleanUnused,
            onSetImageCacheLimit = onSetImageCacheLimit,
            refreshing = storageRefreshing,
        )

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_backup),
            icon = Icons.Filled.Backup,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            MeRow(
                icon = Icons.Filled.UploadFile,
                title = stringResource(Res.string.me_backup_export),
                subtitle = stringResource(Res.string.me_backup_export_desc),
                accent = SettingAccentGreen,
                trailing = { MeArrowTrailing() },
                onClick = if (backupBusy) null else onExportBackup,
            )
            MeRow(
                icon = Icons.Filled.DownloadForOffline,
                title = stringResource(Res.string.me_backup_import),
                subtitle = stringResource(Res.string.me_backup_import_desc),
                accent = SettingAccentBlue,
                trailing = { MeArrowTrailing() },
                onClick = if (backupBusy) null else onRequestImportBackup,
            )
        }
    }
}
