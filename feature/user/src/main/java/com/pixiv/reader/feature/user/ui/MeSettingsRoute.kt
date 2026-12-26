package com.pixiv.reader.feature.user.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.security.DeviceAuthSupport
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.ui.component.rememberApplicationIcon
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.UpdateReleaseDialog
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.MeViewModel
import kotlinx.coroutines.launch

@Composable
fun MeSettingsRoute(
    category: MeSettingsCategory,
    onBack: () -> Unit,
    onReplayTour: () -> Unit = {},
    onApplyWallpaperNow: () -> Unit = {},
    onOpenBlocked: (() -> Unit)? = null,
    onOpenDisclaimer: () -> Unit = {},
    onOpenAppearanceSetup: () -> Unit = {},
    allowCategorySwitch: Boolean = false,
    embedded: Boolean = false,
    viewModel: MeViewModel = hiltViewModel(),
) {
    val device by viewModel.settings.collectAsStateWithLifecycle()
    val settings = device.values
    val editor = viewModel.editor
    val updateRelease by viewModel.updateDialog.collectAsStateWithLifecycle()
    val updateDownloadState by viewModel.updateDownloadState.collectAsStateWithLifecycle()
    val translationSettings by viewModel.translations.settings.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? Activity
    val exportDirPermFailed = stringResource(R.string.me_export_dir_permission_failed)
    val appLockUnavailableMsg = stringResource(R.string.me_app_lock_unavailable)
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    // 嵌入「我的」时由外层收集消息。
    if (!embedded) UiMessageEffect(viewModel.message, notificationHostState)
    MeSettingsPage(
        initial = category,
        allowCategorySwitch = allowCategorySwitch,
        embedded = embedded,
        settings = settings,
        editor = editor,
        drafts = viewModel.drafts,
        network = viewModel.networkSettings,
        saveNetwork = { viewModel.saveNetwork(it) },
        probe = { NetworkSettings(it).probeTargets() },
        translations = viewModel.translations,
        translationSettings = translationSettings,
        onBack = onBack,
        onOpenAppearanceSetup = onOpenAppearanceSetup,
        onOpenBlocked = onOpenBlocked,
        onReplayTour = onReplayTour,
        onOpenDisclaimer = onOpenDisclaimer,
        version = viewModel.versionName,
        appIcon = { rememberApplicationIcon() },
        changelog = { viewModel.changelog.collectAsStateWithLifecycle().value },
        onOpenLink = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
        onCheckUpdate = { viewModel.checkUpdate() },
        onLanguageApplied = { activity?.recreate() },
        supportsDynamicColor = true,
        supportsVolumePaging = true,
        appLock = device.appLockEnabled,
        privacyScreen = device.privacyScreenEnabled,
        setAppLock = { enabled ->
            if (enabled && !DeviceAuthSupport.isAvailable(context)) {
                scope.launch { notificationHostState.show(appLockUnavailableMsg, NotificationType.Error) }
            } else viewModel.setAppLockEnabled(enabled)
        },
        setPrivacyScreen = viewModel::setPrivacyScreenEnabled,
        updateSettings = {
            UpdatePreferences(
                settings.autoUpdate, settings.updateChannel,
                { editor.save(SettingsChange(autoUpdate = it)) },
                { editor.save(SettingsChange(updateChannel = it.value)) },
            )
        },
        wallpaper = {
            MeDesktopWallpaperSection(
                settings, editor, widgets = true, chooseTarget = true,
                onApplyWallpaperNow = {
                    onApplyWallpaperNow()
                    viewModel.notifyAutoWallpaperTriggered()
                },
            )
        },
        storage = {
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.storage.refresh() }
            MeSystemSection(
                novelExportDir = device.novelExportDir,
                storage = viewModel.storage,
                settings = settings,
                editor = editor,
                onPickExportDir = { uri ->
                    // 授权失败时保留原配置。
                    val granted = runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }.isSuccess
                    if (granted) viewModel.setNovelExportDir(uri.toString())
                    else scope.launch { notificationHostState.show(exportDirPermFailed, NotificationType.Error) }
                },
                onResetExportDir = { viewModel.setNovelExportDir("") },
                onExportBackup = viewModel::exportBackup,
                onRequestImportBackup = { pendingImport = it },
            )
        },
        notifications = { NotificationHost(notificationHostState, modifier = it) },
    )
    pendingImport?.let { uri ->
        BackupConfirmation(stringResource(R.string.me_backup_import_confirm_message), dismiss = { pendingImport = null }) {
            viewModel.importBackup(uri)
        }
    }

    updateRelease?.let { release ->
        UpdateReleaseDialog(
            release = release,
            currentVersion = viewModel.versionName,
            fetchHistory = viewModel::fetchHistory,
            title = stringResource(R.string.me_update_available_title, release.tagName),
            dismissText = stringResource(R.string.me_update_later),
            downloadState = updateDownloadState,
            onStartDownload = {
                if (!viewModel.startUpdateDownload(release)) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                    }
                    viewModel.dismissUpdateDialog()
                }
            },
            onCancelDownload = viewModel::cancelUpdateDownload,
            onOpenBrowser = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                }
            },
            onDismiss = viewModel::dismissUpdateDialog,
        )
    }
}
