package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.ui.WindowSizeClass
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
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun MeContent(
    reselectKey: Int,
    onOpenHistory: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenWatchlist: () -> Unit,
    onOpenReadLater: () -> Unit,
    onOpenPixivision: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFanbox: () -> Unit,
    onOpenComic: () -> Unit,
    onOpenTalk: () -> Unit,
    onLogout: () -> Unit,
    account: @Composable (requestLogout: () -> Unit) -> Unit,
    onOpenSettings: (MeSettingsCategory) -> Unit,
    settingsSummary: @Composable (MeSettingsCategory) -> String,
    categories: List<MeSettingsCategory> = MeSettingsCategory.entries,
    snackbarHost: @Composable () -> Unit = {},
) {
    var showLogoutDialog by remember { mutableStateOf(false) }
    val isCompact = currentWindowSizeClass() == WindowSizeClass.Compact
    Scaffold(
        snackbarHost = snackbarHost,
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
            val fanboxTitle = "FANBOX"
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
                    SectionTitle(stringResource(Res.string.me_section_account))
                    account { showLogoutDialog = true }
                }

                // ── 用户内容管理（双列紧凑网格，大幅缩短纵向滚动距离） ──
                item(key = "content") {
                    SectionSpacer()
                    SectionTitle(stringResource(Res.string.user_label_content))
                    val contentItems = listOf(
                        SettingsCardItem(Icons.Filled.Favorite, stringResource(Res.string.me_bookmarks_title), stringResource(Res.string.me_bookmarks_desc), accent = SettingAccentPink, onClick = onOpenBookmarks),
                        SettingsCardItem(Icons.Filled.History, stringResource(Res.string.history_title), stringResource(Res.string.me_history_desc), accent = SettingAccentBlue, onClick = onOpenHistory),
                        SettingsCardItem(Icons.Filled.Schedule, stringResource(Res.string.read_later_title), stringResource(Res.string.me_read_later_desc), accent = SettingAccentOrange, onClick = onOpenReadLater),
                        SettingsCardItem(Icons.Filled.Notifications, stringResource(Res.string.me_watchlist_title), stringResource(Res.string.me_watchlist_desc), accent = SettingAccentGreen, onClick = onOpenWatchlist),
                        SettingsCardItem(Icons.Filled.Download, stringResource(Res.string.downloads_title), stringResource(Res.string.me_downloads_desc), accent = SettingAccentViolet, onClick = onOpenDownloads),
                        SettingsCardItem(Icons.Filled.Block, stringResource(Res.string.me_blocked_title), stringResource(Res.string.me_blocked_desc), accent = SettingAccentTeal, onClick = onOpenBlocked),
                    )
                    MeQuickGrid(
                        items = contentItems,
                        columns = if (isCompact) 2 else 3,
                    )
                }

                // ── pixiv 生态 ──
                item(key = "ecosystem") {
                    SectionSpacer()
                    SectionTitle(stringResource(Res.string.me_section_ecosystem))
                    val ecoItems = listOf(
                        SettingsCardItem(
                            Icons.Filled.FavoriteBorder,
                            fanboxTitle,
                            stringResource(Res.string.me_fanbox_desc),
                            accent = SettingAccentAmber,
                            onClick = onOpenFanbox,
                        ),
                        SettingsCardItem(
                            Icons.Filled.AutoStories,
                            "pixiv COMIC",
                            stringResource(Res.string.me_comic_desc),
                            accent = SettingAccentOrange,
                            onClick = onOpenComic,
                        ),
                        SettingsCardItem(
                            Icons.Filled.Email,
                            stringResource(Res.string.me_talk_title),
                            stringResource(Res.string.me_talk_desc),
                            accent = SettingAccentBlue,
                            onClick = onOpenTalk,
                        ),
                        SettingsCardItem(
                            Icons.Filled.TravelExplore,
                            "pixivision",
                            stringResource(Res.string.me_pixivision_desc),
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
                    SectionTitle(stringResource(Res.string.me_section_settings))
                    MeItemGroup(categories.map { category ->
                        SettingsCardItem(
                            icon = category.icon,
                            title = stringResource(category.titleRes),
                            description = settingsSummary(category),
                            accent = category.accent,
                            onClick = { onOpenSettings(category) },
                        )
                    })
                }
            }
        }
    }

    if (showLogoutDialog) {
        ConfirmDialog(
            title = stringResource(Res.string.me_logout_confirm_title),
            message = stringResource(Res.string.me_logout_confirm_message),
            confirmText = stringResource(Res.string.me_logout),
            variant = ConfirmDialogVariant.WARNING,
            onConfirm = {
                showLogoutDialog = false
                onLogout()
            },
            onDismiss = { showLogoutDialog = false },
        )
    }
}
