package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.ui.component.card.ProfileHeaderData
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.MeViewModel

@Composable
fun MeRoute(
    onAddAccount: () -> Unit,
    onLogout: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenWatchlist: () -> Unit,
    onOpenReadLater: () -> Unit,
    onOpenPixivision: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenFanbox: () -> Unit,
    onOpenFanboxWeb: (String, String) -> Unit,
    onOpenComic: () -> Unit,
    onReplayTour: () -> Unit,
    onApplyWallpaperNow: () -> Unit,
    onOpenDisclaimer: () -> Unit,
    onOpenAppearanceSetup: () -> Unit,
    onOpenSettings: (MeSettingsCategory) -> Unit = {},
    reselectKey: Int = 0,
    viewModel: MeViewModel = hiltViewModel(),
) {
    val user = viewModel.user
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    MeContent(
        reselectKey = reselectKey,
        onOpenHistory = onOpenHistory,
        onOpenBookmarks = onOpenBookmarks,
        onOpenWatchlist = onOpenWatchlist,
        onOpenReadLater = onOpenReadLater,
        onOpenPixivision = onOpenPixivision,
        onOpenBlocked = onOpenBlocked,
        onOpenDownloads = onOpenDownloads,
        onOpenFanbox = {
            if (viewModel.hasFanboxSession()) onOpenFanbox()
            else onOpenFanboxWeb(FanboxHeaderInterceptor.FANBOX_LOGIN_URL, "FANBOX")
        },
        onOpenComic = onOpenComic,
        onOpenTalk = viewModel::openTalk,
        onLogout = onLogout,
        account = { requestLogout ->
            MeAccountSection(
                accounts = viewModel.otherAccounts.map { it.id to (it.name ?: it.account.orEmpty()) },
                onSwitch = viewModel::switchAccount,
                onAdd = onAddAccount,
                profile = ProfileHeaderData(user),
                onClickProfile = user?.id?.let { uid -> { onOpenUser(uid) } },
                onLogout = requestLogout,
            )
        },
        onOpenSettings = onOpenSettings,
        settingsPane = { category, close ->
            MeSettingsRoute(
                category = category,
                embedded = true,
                viewModel = viewModel,
                onBack = close,
                onReplayTour = {
                    close()
                    onReplayTour()
                },
                onApplyWallpaperNow = onApplyWallpaperNow,
                onOpenBlocked = onOpenBlocked,
                onOpenDisclaimer = onOpenDisclaimer,
                onOpenAppearanceSetup = onOpenAppearanceSetup,
            )
        },
        settingsSummary = { category ->
            val device by viewModel.settings.collectAsStateWithLifecycle()
            settingsSummary(
                category, device.values, viewModel.versionName,
                translation = { viewModel.translations.settings.collectAsStateWithLifecycle().value },
                storage = {
                    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.storage.refreshPreview() }
                    val bytes by viewModel.storage.cacheBytes.collectAsStateWithLifecycle()
                    storageSummary(bytes, rememberExportDirName(device.novelExportDir))
                },
                wallpaperOff = {
                    stringResource(R.string.me_settings_desktop_summary_widget, widgetSourceLabel(device.values.widgetSource))
                },
                appLock = device.appLockEnabled,
                privacyScreen = device.privacyScreenEnabled,
            )
        },
        snackbarHost = {
            NotificationHost(
                notificationHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    )
}
