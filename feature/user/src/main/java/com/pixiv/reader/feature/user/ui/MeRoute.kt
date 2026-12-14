package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.network.fanbox.FanboxHeaderInterceptor
import com.pixiv.reader.core.ui.component.card.ProfileHeaderData
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.SettingsCardItem
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.list.ScrollToTopEffect
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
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

    val isCompact = currentWindowSizeClass() == WindowSizeClass.Compact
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

    Scaffold(
        snackbarHost = {
            NotificationHost(
                notificationHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
        // 沉浸式底部：底部 inset 置 0（内容直通系统导航栏），顶部保留状态栏避让（本页无 TopAppBar）
        contentWindowInsets = WindowInsets.statusBars,
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            val listState = rememberLazyListState()
            ScrollToTopEffect(reselectKey) { listState.animateScrollToItem(0) }
            val fanboxTitle = stringResource(R.string.me_fanbox_title)
            val navBarBottomPadding = LocalNavBarBottomPadding.current
            val systemNavBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = Spacing.lg,
                    end = Spacing.lg,
                    bottom = Spacing.lg + navBarBottomPadding + systemNavBottomPadding,
                ),
            ) {
                // ── 账号信息 ──
                item(key = "account") {
                    SectionTitle(stringResource(R.string.me_section_account))
                    MeAccountSection(
                        accounts = viewModel.otherAccounts,
                        onSwitch = viewModel::switchAccount,
                        onAdd = onAddAccount,
                        profile = ProfileHeaderData(user),
                        onClickProfile = viewModel.ownUid?.let { uid -> { onOpenUser(uid) } },
                        onLogout = { showLogoutDialog = true },
                    )
                }

                // ── 用户内容管理（双列紧凑网格，大幅缩短纵向滚动距离） ──
                item(key = "content") {
                    SectionSpacer()
                    SectionTitle(stringResource(R.string.me_section_content))
                    val contentItems = listOf(
                        SettingsCardItem(Icons.Filled.Favorite, stringResource(R.string.me_bookmarks_title), stringResource(R.string.me_bookmarks_desc), accent = SettingAccentPink, onClick = onOpenBookmarks),
                        SettingsCardItem(Icons.Filled.History, stringResource(R.string.me_history_title), stringResource(R.string.me_history_desc), accent = SettingAccentBlue, onClick = onOpenHistory),
                        SettingsCardItem(Icons.Filled.Schedule, stringResource(R.string.me_read_later_title), stringResource(R.string.me_read_later_desc), accent = SettingAccentOrange, onClick = onOpenReadLater),
                        SettingsCardItem(Icons.Filled.Notifications, stringResource(R.string.me_watchlist_title), stringResource(R.string.me_watchlist_desc), accent = SettingAccentGreen, onClick = onOpenWatchlist),
                        SettingsCardItem(Icons.Filled.Download, stringResource(R.string.me_downloads_title), stringResource(R.string.me_downloads_desc), accent = SettingAccentViolet, onClick = onOpenDownloads),
                        SettingsCardItem(Icons.Filled.Block, stringResource(R.string.me_blocked_title), stringResource(R.string.me_blocked_desc), accent = SettingAccentTeal, onClick = onOpenBlocked),
                    )
                    MeQuickGrid(
                        items = contentItems,
                        columns = if (isCompact) 2 else 3,
                    )
                }

                // ── pixiv 生态 ──
                item(key = "ecosystem") {
                    SectionSpacer()
                    SectionTitle(stringResource(R.string.me_section_ecosystem))
                    val ecoItems = listOf(
                        SettingsCardItem(
                            Icons.Filled.FavoriteBorder,
                            fanboxTitle,
                            stringResource(R.string.me_fanbox_desc),
                            accent = SettingAccentAmber,
                            // FANBOX 按登录态分流：已登录进原生首页，否则进 App 内可见 WebView 登录
                            onClick = {
                                if (viewModel.hasFanboxSession()) {
                                    onOpenFanbox()
                                } else {
                                    onOpenFanboxWeb(FanboxHeaderInterceptor.FANBOX_LOGIN_URL, fanboxTitle)
                                }
                            },
                        ),
                        SettingsCardItem(
                            Icons.Filled.AutoStories,
                            stringResource(R.string.me_comic_title),
                            stringResource(R.string.me_comic_desc),
                            accent = SettingAccentOrange,
                            onClick = onOpenComic,
                        ),
                        SettingsCardItem(
                            Icons.Filled.Email,
                            stringResource(R.string.me_talk_title),
                            stringResource(R.string.me_talk_desc),
                            accent = SettingAccentBlue,
                            onClick = { viewModel.openEcosystemPage("https://www.pixiv.net/message.php") },
                        ),
                        SettingsCardItem(
                            Icons.Filled.TravelExplore,
                            stringResource(R.string.me_pixivision_title),
                            stringResource(R.string.me_pixivision_desc),
                            accent = SettingAccentTeal,
                            onClick = onOpenPixivision,
                        ),
                    )
                    MeQuickGrid(
                        items = ecoItems,
                        columns = 2,
                    )
                }

                // ── 分类设置入口（按功能域拆入二级页面，行内直接呈现当前配置摘要） ──
                item(key = "settings") {
                    SectionSpacer()
                    SectionTitle(stringResource(R.string.me_section_settings))
                    val settingsEntries = listOf(
                        SettingsCardItem(
                            icon = Icons.Filled.Palette,
                            title = stringResource(R.string.me_settings_appearance_title),
                            description = appearanceSummary,
                            accent = SettingAccentViolet,
                            onClick = { onOpenSettings(MeSettingsCategory.APPEARANCE) },
                        ),
                        SettingsCardItem(
                            icon = Icons.Filled.Tune,
                            title = stringResource(R.string.me_settings_browse_title),
                            description = browseSummary,
                            accent = SettingAccentBlue,
                            onClick = { onOpenSettings(MeSettingsCategory.BROWSE) },
                        ),
                        SettingsCardItem(
                            icon = Icons.Filled.Translate,
                            title = stringResource(R.string.me_settings_translation_title),
                            description = translationSummary,
                            accent = SettingAccentAmber,
                            onClick = { onOpenSettings(MeSettingsCategory.TRANSLATION) },
                        ),
                        SettingsCardItem(
                            Icons.Filled.Language,
                            stringResource(R.string.network_title),
                            stringResource(R.string.network_summary),
                            accent = SettingAccentTeal,
                            onClick = { onOpenSettings(MeSettingsCategory.NETWORK) },
                        ),
                        SettingsCardItem(
                            icon = Icons.Filled.Shield,
                            title = stringResource(R.string.me_settings_privacy_title),
                            description = privacySummary,
                            accent = SettingAccentPink,
                            onClick = { onOpenSettings(MeSettingsCategory.PRIVACY) },
                        ),
                        SettingsCardItem(
                            icon = Icons.Filled.Wallpaper,
                            title = stringResource(R.string.me_settings_desktop_wallpaper_title),
                            description = desktopWallpaperSummary,
                            accent = SettingAccentOrange,
                            onClick = { onOpenSettings(MeSettingsCategory.DESKTOP_WALLPAPER) },
                        ),
                        SettingsCardItem(
                            icon = Icons.Filled.FolderCopy,
                            title = stringResource(R.string.me_settings_storage_title),
                            description = storageSummary,
                            accent = SettingAccentTeal,
                            onClick = { onOpenSettings(MeSettingsCategory.STORAGE) },
                        ),
                        SettingsCardItem(
                            icon = Icons.Filled.Info,
                            title = stringResource(R.string.me_settings_about_title),
                            description = aboutSummary,
                            accent = SettingAccentGreen,
                            onClick = { onOpenSettings(MeSettingsCategory.ABOUT) },
                        ),
                    )
                    MeItemGroup(settingsEntries)
                }
            }
        }
    }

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
