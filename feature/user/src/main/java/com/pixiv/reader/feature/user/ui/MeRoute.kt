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
    val user by viewModel.user.collectAsStateWithLifecycle()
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
        onOpenTalk = { viewModel.openEcosystemPage("https://www.pixiv.net/message.php") },
        onLogout = onLogout,
        account = { requestLogout ->
            MeAccountSection(
                accounts = viewModel.otherAccounts.map { it.id to (it.name ?: it.account.orEmpty()) },
                onSwitch = viewModel::switchAccount,
                onAdd = onAddAccount,
                profile = ProfileHeaderData(user),
                onClickProfile = viewModel.ownUid?.let { uid -> { onOpenUser(uid) } },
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
        settingsSummary = { viewModel.settingsSummary(it) },
        snackbarHost = {
            NotificationHost(
                notificationHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    )
}

// 仅手机列表展示摘要，宽屏分类栏无需为此订阅所有偏好或扫描缓存。
@Composable
private fun MeViewModel.settingsSummary(category: MeSettingsCategory): String = when (category) {
    MeSettingsCategory.APPEARANCE -> {
        val mode by themeMode.collectAsStateWithLifecycle()
        val language by appLanguage.collectAsStateWithLifecycle()
        "${themeModeLabel(mode)} · ${appearanceLanguageLabel(language)}"
    }
    MeSettingsCategory.BROWSE -> {
        val orientation by viewerOrientation.collectAsStateWithLifecycle()
        val sort by followSortMode.collectAsStateWithLifecycle()
        "${viewerOrientationLabel(orientation)} · ${followSortModeLabel(sort)}"
    }
    MeSettingsCategory.TRANSLATION -> translationSettingsSummary(translationSettings.collectAsStateWithLifecycle().value)
    MeSettingsCategory.NETWORK -> stringResource(R.string.network_summary)
    MeSettingsCategory.PRIVACY -> {
        val r18 by hideR18.collectAsStateWithLifecycle()
        val ai by hideAi.collectAsStateWithLifecycle()
        val lock by appLockEnabled.collectAsStateWithLifecycle()
        val privacy by privacyScreenEnabled.collectAsStateWithLifecycle()
        buildList {
            if (r18) add(stringResource(R.string.me_settings_filter_r18_short))
            if (ai) add(stringResource(R.string.me_settings_filter_ai_short))
            if (lock) add(stringResource(R.string.me_app_lock_title))
            if (privacy) add(stringResource(R.string.me_privacy_screen_title))
        }.joinToString(" · ").ifBlank { stringResource(R.string.me_settings_privacy_summary_none) }
    }
    MeSettingsCategory.DESKTOP_WALLPAPER -> {
        val enabled by autoWallpaperEnabled.collectAsStateWithLifecycle()
        if (enabled) {
            val interval by autoWallpaperInterval.collectAsStateWithLifecycle()
            stringResource(R.string.me_settings_desktop_summary_wallpaper_on, autoWallpaperIntervalLabel(interval))
        } else {
            val source by widgetSource.collectAsStateWithLifecycle()
            stringResource(R.string.me_settings_desktop_summary_widget, widgetSourceLabel(source))
        }
    }
    MeSettingsCategory.STORAGE -> {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshCacheSize() }
        val size by cacheSize.collectAsStateWithLifecycle()
        val directory by novelExportDir.collectAsStateWithLifecycle()
        "${stringResource(R.string.me_cache_size, size)} · ${rememberExportDirName(directory)}"
    }
    MeSettingsCategory.ABOUT -> stringResource(R.string.me_settings_about_summary, versionName)
}
