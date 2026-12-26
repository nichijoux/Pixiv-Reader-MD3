package com.pixiv.reader.shared.library

import com.pixiv.reader.shared.design.LocalDeviceSettings
import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.state.SettingsEditor
import com.pixiv.reader.feature.user.state.StorageSession
import com.pixiv.reader.shared.design.rememberLibraryEdits
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.feature.user.ui.rememberBackupImport
import com.pixiv.reader.feature.user.ui.MeSystemLayout
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun rememberStorageSession(): StorageSession {
    val app = LocalApp.current
    val edits = app.rememberLibraryEdits()
    return remember(app, edits) {
        StorageSession(
            app.library, edits, app.localActions, failure = { app.message(it, MessageType.ERROR) },
            cleaned = { confirmed, removed ->
                val changed = confirmed != null && removed != confirmed.reclaimable
                app.message(if (changed) Res.string.desktop_cache_changed else Res.string.me_cache_cleared)
            },
        )
    }
}

@Composable
internal fun StoragePanel(editor: SettingsEditor, storage: StorageSession) {
    val app = LocalApp.current
    val confirmImport = rememberBackupImport<suspend () -> Unit>(storage, stringResource(Res.string.desktop_backup_hint)) {
        storage.backup(importing = true, action = it) { app.message(Res.string.desktop_import_done) }
    }
    val device = LocalDeviceSettings.current
    val output = device.novelExportDir.ifBlank { app.actions.defaultOutput }

    LaunchedEffect(storage, device.values.cacheLimit) { storage.refresh() }
    MeSystemLayout(
        exportDirName = output,
        hasCustomDir = device.novelExportDir.isNotBlank(),
        storage = storage,
        settings = device.values,
        editor = editor,
        imageFolder = output.replace('\\', '/').trimEnd('/'),
        onPickExportDir = {
            app.runTask {
                app.actions.chooseFolder()?.let { dir -> app.changePreferences { it.copy(outputFolder = dir) } }
            }
        },
        onResetExportDir = { app.runTask { app.changePreferences { it.copy(outputFolder = "") } } },
        onExportBackup = {
            storage.backup(importing = false, action = app.actions::exportBackup) {
                if (it) app.message(Res.string.desktop_export_done)
            }
        },
        onRequestImportBackup = { storage.choose(app.actions::chooseBackup, confirmImport) },
    )
}
