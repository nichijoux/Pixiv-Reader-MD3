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
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Feed

@Composable
fun MeRoute(
    pages: PageActions,
    onLogout: () -> Unit,
    onOpenFanboxWeb: (String, String) -> Unit,
    onReplayTour: () -> Unit,
    onApplyWallpaperNow: () -> Unit,
    onOpenAppearanceSetup: () -> Unit,
    reselectKey: Int = 0,
    viewModel: MeViewModel = hiltViewModel(),
) {
    val user = viewModel.user
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    MeContent(
        reselectKey = reselectKey,
        pages = pages,
        onOpenFanbox = {
            if (viewModel.hasFanboxSession()) pages.openList(Feed.FANBOX)
            else onOpenFanboxWeb(FanboxHeaderInterceptor.FANBOX_LOGIN_URL, "FANBOX")
        },
        onOpenTalk = viewModel::openTalk,
        onLogout = onLogout,
        account = { requestLogout ->
            MeAccountSection(
                accounts = viewModel.otherAccounts.map { it.id to (it.name ?: it.account.orEmpty()) },
                onSwitch = viewModel::switchAccount,
                onAdd = pages::addAccount,
                profile = ProfileHeaderData(user),
                onClickProfile = user?.id?.let { uid -> { pages.openUser(uid) } },
                onLogout = requestLogout,
            )
        },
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
                onOpenBlocked = pages::openBlocked,
                onOpenDisclaimer = pages::openDisclaimer,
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
