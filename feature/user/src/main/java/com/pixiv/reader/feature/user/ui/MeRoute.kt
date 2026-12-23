package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.ui.component.card.ProfileHeaderData
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.SettingsCardItem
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
    onOpenSettings: (MeSettingsCategory) -> Unit = {},
    // 主壳「再次点击当前 Tab」回顶信号（计数 key，变化即滚回顶部）
    reselectKey: Int = 0,
    viewModel: MeViewModel = hiltViewModel(),
) {
    val user by viewModel.user.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val viewerOrientation by viewModel.viewerOrientation.collectAsStateWithLifecycle()
    val followSortMode by viewModel.followSortMode.collectAsStateWithLifecycle()
    val hideR18 by viewModel.hideR18.collectAsStateWithLifecycle()
    val hideAi by viewModel.hideAi.collectAsStateWithLifecycle()
    val appLockEnabled by viewModel.appLockEnabled.collectAsStateWithLifecycle()
    val privacyScreenEnabled by viewModel.privacyScreenEnabled.collectAsStateWithLifecycle()
    val widgetSource by viewModel.widgetSource.collectAsStateWithLifecycle()
    val autoWallpaperEnabled by viewModel.autoWallpaperEnabled.collectAsStateWithLifecycle()
    val autoWallpaperInterval by viewModel.autoWallpaperInterval.collectAsStateWithLifecycle()
    val cacheSize by viewModel.cacheSize.collectAsStateWithLifecycle()
    val novelExportDir by viewModel.novelExportDir.collectAsStateWithLifecycle()
    val translationSettings by viewModel.translationSettings.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    var showLogoutDialog by remember { mutableStateOf(false) }

    // 从存储设置页清缓存返回后刷新摘要显示
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCacheSize()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    UiMessageEffect(viewModel.message, notificationHostState)

    val exportDirName = rememberExportDirName(novelExportDir)

    val appearanceSummary = "${themeModeLabel(themeMode)} · ${appearanceLanguageLabel(appLanguage)}"
    val browseSummary = "${viewerOrientationLabel(viewerOrientation)} · ${followSortModeLabel(followSortMode)}"
    val translationSummary = translationSettingsSummary(translationSettings)
    val privacySummary = buildList {
        if (hideR18) add(stringResource(R.string.me_settings_filter_r18_short))
        if (hideAi) add(stringResource(R.string.me_settings_filter_ai_short))
        if (appLockEnabled) add(stringResource(R.string.me_app_lock_title))
        if (privacyScreenEnabled) add(stringResource(R.string.me_privacy_screen_title))
    }.ifEmpty {
        listOf(stringResource(R.string.me_settings_privacy_summary_none))
    }.joinToString(" · ")
    val desktopWallpaperSummary = if (autoWallpaperEnabled) {
        stringResource(
            R.string.me_settings_desktop_summary_wallpaper_on,
            autoWallpaperIntervalLabel(autoWallpaperInterval),
        )
    } else {
        stringResource(
            R.string.me_settings_desktop_summary_widget,
            widgetSourceLabel(widgetSource),
        )
    }
    val storageSummary = "${stringResource(R.string.me_cache_size, cacheSize)} · $exportDirName"
    val aboutSummary = stringResource(R.string.me_settings_about_summary, viewModel.versionName)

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
        account = {
            MeAccountSection(
                accounts = viewModel.otherAccounts.map { it.id to (it.name ?: it.account.orEmpty()) },
                onSwitch = viewModel::switchAccount,
                onAdd = onAddAccount,
                profile = ProfileHeaderData(user),
                onClickProfile = viewModel.ownUid?.let { uid -> { onOpenUser(uid) } },
                onLogout = { showLogoutDialog = true },
            )
        },
        settings = {
            val settingsEntries = MeSettingsCategory.entries.map { category ->
                SettingsCardItem(
                    icon = category.icon,
                    title = stringResource(category.titleRes),
                    description = when (category) {
                        MeSettingsCategory.APPEARANCE -> appearanceSummary
                        MeSettingsCategory.BROWSE -> browseSummary
                        MeSettingsCategory.TRANSLATION -> translationSummary
                        MeSettingsCategory.NETWORK -> stringResource(R.string.network_summary)
                        MeSettingsCategory.PRIVACY -> privacySummary
                        MeSettingsCategory.DESKTOP_WALLPAPER -> desktopWallpaperSummary
                        MeSettingsCategory.STORAGE -> storageSummary
                        MeSettingsCategory.ABOUT -> aboutSummary
                    },
                    accent = category.accent,
                    onClick = { onOpenSettings(category) },
                )
            }
            MeItemGroup(settingsEntries)
        },
        snackbarHost = {
            NotificationHost(
                notificationHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    )

    if (showLogoutDialog) {
        ConfirmDialog(
            title = stringResource(R.string.me_logout_confirm_title),
            message = stringResource(R.string.me_logout_confirm_message),
            confirmText = stringResource(R.string.me_logout),
            variant = ConfirmDialogVariant.WARNING,
            onConfirm = {
                onLogout()
                showLogoutDialog = false
            },
            onDismiss = { showLogoutDialog = false },
        )
    }
}
