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
import androidx.compose.runtime.collectAsState
import com.pixiv.reader.feature.user.data.storageSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.datastore.SettingsSnapshot
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.feature.user.state.SettingsEditor
import com.pixiv.reader.feature.user.state.StorageSession
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private enum class Template { ILLUST, NOVEL }

@Composable
fun MeSystemLayout(
    exportDirName: String,
    hasCustomDir: Boolean,
    storage: StorageSession,
    settings: SettingsSnapshot,
    editor: SettingsEditor,
    imageFolder: String = "Pictures/PixivReader",
    onPickExportDir: () -> Unit,
    onResetExportDir: () -> Unit,
    onExportBackup: () -> Unit,
    onRequestImportBackup: () -> Unit,
    notificationSubtitle: String? = null,
    onManageNotifications: (() -> Unit)? = null,
) {
    val backupBusy by storage.backupBusy.collectAsState()
    val bytes by storage.cacheBytes.collectAsState()
    var template by remember { mutableStateOf<Template?>(null) }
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
                checked = settings.folderByAuthor,
                accent = SettingAccentBlue,
                onCheckedChange = { editor.save(SettingsChange(illustFolderByAuthor = it)) },
            )
            MeRow(
                icon = Icons.Filled.Image,
                title = stringResource(Res.string.me_illust_file_name_template),
                subtitle = settings.imageTemplate,
                subtitleMaxLines = 1,
                accent = SettingAccentOrange,
                trailing = { MeArrowTrailing() },
                onClick = { template = Template.ILLUST },
            )
            MeRow(
                icon = Icons.Filled.Description,
                title = stringResource(Res.string.me_novel_file_name_template),
                subtitle = settings.novelTemplate,
                subtitleMaxLines = 1,
                accent = SettingAccentOrange,
                trailing = { MeArrowTrailing() },
                onClick = { template = Template.NOVEL },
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
            state = storage.usage.collectAsState().value,
            cacheSize = bytes?.let(::storageSize) ?: stringResource(Res.string.me_cache_calculating),
            imageCacheLimit = settings.cacheLimit,
            onRefresh = storage::refresh,
            onClearCache = storage::clearCache,
            onClean = storage::cleanUnused,
            onSetImageCacheLimit = { editor.save(SettingsChange(imageCacheLimit = it.value)) },
            refreshing = storage.refreshing.collectAsState().value,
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
    fun saveIllust(value: String) {
        editor.save(SettingsChange(illustFileNameTemplate = value))
        template = null
    }
    fun saveNovel(single: String, series: String) {
        editor.saveTemplates(single, series)
        template = null
    }
    when (template) {
        Template.ILLUST -> IllustFileNameTemplateDialog(
            initialTemplate = settings.imageTemplate,
            folderByAuthor = settings.folderByAuthor,
            outputFolder = imageFolder,
            onSave = ::saveIllust,
            onReset = { saveIllust(IllustFileNameTemplate.DEFAULT) },
            onDismiss = { template = null },
        )
        Template.NOVEL -> NovelFileNameTemplateDialog(
            initialSingle = settings.novelTemplate,
            initialSeries = settings.seriesTemplate,
            onSave = ::saveNovel,
            onReset = { saveNovel(NovelFileNameTemplate.DEFAULT_SINGLE, NovelFileNameTemplate.DEFAULT_SERIES) },
            onDismiss = { template = null },
        )
        null -> Unit
    }
}

@Composable
fun <T : Any> rememberBackupImport(storage: StorageSession, message: String, restore: (T) -> Unit): (T) -> Unit {
    // 文件或 URI 只在当前宿主等待确认。换账号和离开设置后不能继续提交。
    var pending by remember(storage) { mutableStateOf<T?>(null) }
    pending?.let { selected ->
        ConfirmDialog(
            title = stringResource(Res.string.me_backup_import_confirm_title),
            message = message,
            confirmText = stringResource(Res.string.me_backup_import_confirm_action),
            variant = ConfirmDialogVariant.WARNING,
            onConfirm = {
                pending = null
                restore(selected)
            },
            onDismiss = { pending = null },
        )
    }
    return { pending = it }
}
