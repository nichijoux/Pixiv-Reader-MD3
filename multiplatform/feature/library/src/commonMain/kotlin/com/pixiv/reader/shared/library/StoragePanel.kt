package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.format.IllustFileNameTemplate
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.model.StorageUsage
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.feature.user.ui.IllustFileNameTemplateDialog
import com.pixiv.reader.feature.user.ui.MeSystemLayout
import com.pixiv.reader.feature.user.ui.NovelFileNameTemplateDialog
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

private enum class Template { ILLUST, NOVEL }

@Composable
internal fun StoragePanel(saved: Preferences) {
    val app = LocalApp.current
    var template by remember { mutableStateOf<Template?>(null) }
    var storage by remember { mutableStateOf<LoadState<StorageUsage>>(LoadState.Loading) }
    var refreshing by remember { mutableStateOf(false) }
    var scan by remember { mutableIntStateOf(0) }
    var backupBusy by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    val output = saved.outputFolder.ifBlank { app.actions.defaultOutput }
    val illustTemplate = saved.fileTemplate.ifBlank { IllustFileNameTemplate.DEFAULT }

    LaunchedEffect(scan, saved.imageCacheLimit) {
        refreshing = true
        try {
            storage = LoadState.Content(app.library.storageUsage())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            storage = LoadState.Error()
        } finally {
            refreshing = false
        }
    }

    fun save(update: (Preferences) -> Preferences) {
        app.runTask { app.changePreferences(update) }
    }
    fun backup(block: suspend () -> Unit) {
        if (backupBusy) return
        backupBusy = true
        app.runTask {
            try {
                block()
            } finally {
                backupBusy = false
            }
        }
    }
    fun clean(confirmed: StorageUsage? = null) {
        if (refreshing) return
        refreshing = true
        app.runTask(Res.string.storage_clean_failed) {
            try {
                if (confirmed == null) {
                    app.library.clearCache()
                    app.message(Res.string.me_cache_cleared)
                } else {
                    val removed = app.library.cleanUnused(confirmed)
                    app.message(if (removed == confirmed.reclaimable) Res.string.me_cache_cleared else Res.string.desktop_cache_changed)
                }
            } finally {
                scan++
            }
        }
    }

    MeSystemLayout(
        exportDirName = output,
        hasCustomDir = saved.outputFolder.isNotBlank(),
        storage = storage,
        storageRefreshing = refreshing,
        cacheSize = stringResource(Res.string.me_cache_calculating),
        imageCacheLimit = ImageCacheLimit.from(saved.imageCacheLimit),
        illustFolderByAuthor = saved.authorFolders,
        illustFileNameTemplate = illustTemplate,
        novelFileNameTemplate = saved.novelFileTemplate,
        onPickExportDir = {
            app.runTask {
                app.actions.chooseFolder()?.let { dir -> app.changePreferences { it.copy(outputFolder = dir) } }
            }
        },
        onResetExportDir = { save { it.copy(outputFolder = "") } },
        onSetIllustFolderByAuthor = { enabled -> save { it.copy(authorFolders = enabled) } },
        onOpenIllustFileNameTemplate = { template = Template.ILLUST },
        onOpenFileNameTemplate = { template = Template.NOVEL },
        onRefreshStorage = { scan++ },
        onCleanUnused = { clean(it) },
        onSetImageCacheLimit = { limit -> save { it.copy(imageCacheLimit = limit.value) } },
        onClearCache = { clean() },
        backupBusy = backupBusy,
        onExportBackup = {
            backup { if (app.actions.exportBackup()) app.message(Res.string.desktop_export_done) }
        },
        onRequestImportBackup = { backup { pendingImport = app.actions.chooseBackup() } },
    )
    when (template) {
        Template.ILLUST -> IllustFileNameTemplateDialog(
            initialTemplate = illustTemplate,
            folderByAuthor = saved.authorFolders,
            outputFolder = output.replace('\\', '/').trimEnd('/'),
            onSave = { value ->
                save { it.copy(fileTemplate = value) }
                template = null
            },
            onReset = {
                save { it.copy(fileTemplate = IllustFileNameTemplate.DEFAULT) }
                template = null
            },
            onDismiss = { template = null },
        )
        Template.NOVEL -> NovelFileNameTemplateDialog(
            initialSingle = saved.novelFileTemplate,
            initialSeries = saved.seriesFileTemplate,
            onSave = { single, series ->
                save { it.copy(novelFileTemplate = single, seriesFileTemplate = series) }
                template = null
            },
            onReset = {
                save { it.copy(
                    novelFileTemplate = NovelFileNameTemplate.DEFAULT_SINGLE,
                    seriesFileTemplate = NovelFileNameTemplate.DEFAULT_SERIES,
                ) }
                template = null
            },
            onDismiss = { template = null },
        )
        null -> Unit
    }
    pendingImport?.let { restore ->
        ConfirmDialog(
            title = stringResource(Res.string.me_backup_import_confirm_title),
            message = stringResource(Res.string.desktop_backup_hint),
            confirmText = stringResource(Res.string.me_backup_import_confirm_action),
            variant = ConfirmDialogVariant.WARNING,
            onConfirm = {
                pendingImport = null
                backup {
                    app.localActions.restoreBackup { restore() }
                    scan++
                    app.message(Res.string.desktop_import_done)
                }
            },
            onDismiss = { pendingImport = null },
        )
    }
}
