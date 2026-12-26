package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.state.SettingsEditor
import com.pixiv.reader.feature.user.state.StorageSession
import com.pixiv.reader.shared.design.rememberLibraryEdits
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.feature.user.ui.BackupConfirmation
import com.pixiv.reader.feature.user.ui.MeSystemLayout
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun rememberStorageSession(): StorageSession {
    val app = LocalApp.current
    val edits = app.rememberLibraryEdits()
    return remember(app, edits) {
        StorageSession(
            app.library, edits, failure = { app.message(it, MessageType.ERROR) },
            cleaned = { confirmed, removed ->
                val changed = confirmed != null && removed != confirmed.reclaimable
                app.message(if (changed) Res.string.desktop_cache_changed else Res.string.me_cache_cleared)
            },
        )
    }
}

@Composable
internal fun StoragePanel(saved: Preferences, editor: SettingsEditor, storage: StorageSession) {
    val app = LocalApp.current
    var pendingImport by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    val output = saved.outputFolder.ifBlank { app.actions.defaultOutput }

    LaunchedEffect(storage, saved.imageCacheLimit) { storage.refresh() }
    MeSystemLayout(
        exportDirName = output,
        hasCustomDir = saved.outputFolder.isNotBlank(),
        storage = storage,
        settings = saved.settings,
        editor = editor,
        imageFolder = output.replace('\\', '/').trimEnd('/'),
        onPickExportDir = {
            app.runTask {
                app.actions.chooseFolder()?.let { dir -> app.changePreferences { it.copy(outputFolder = dir) } }
            }
        },
        onResetExportDir = { app.runTask { app.changePreferences { it.copy(outputFolder = "") } } },
        onExportBackup = {
            storage.backup { if (app.actions.exportBackup()) app.message(Res.string.desktop_export_done) }
        },
        onRequestImportBackup = { storage.backup { pendingImport = app.actions.chooseBackup() } },
    )
    pendingImport?.let { restore ->
        BackupConfirmation(stringResource(Res.string.desktop_backup_hint), dismiss = { pendingImport = null }) {
            storage.backup {
                app.localActions.restoreBackup { restore() }
                storage.refresh()
                app.message(Res.string.desktop_import_done)
            }
        }
    }
}
