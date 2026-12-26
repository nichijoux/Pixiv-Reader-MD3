package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.SettingsCardItem
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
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
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.resources.*

@Composable
fun MeContent(
    reselectKey: Int,
    pages: PageActions,
    onOpenFanbox: () -> Unit = { pages.openList(Feed.FANBOX) },
    onOpenTalk: () -> Unit,
    onLogout: () -> Unit,
    account: @Composable (requestLogout: () -> Unit) -> Unit,
    onOpenSettings: (MeSettingsCategory) -> Unit = { pages.navigate(Destination.Settings(it.routeValue)) },
    settingsSummary: @Composable (MeSettingsCategory) -> String,
    settingsPane: @Composable (MeSettingsCategory, onClose: () -> Unit) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    var showLogoutDialog by remember { mutableStateOf(false) }
    var selectedRoute by rememberSaveable { mutableStateOf<String?>(null) }
    val categories = MeSettingsCategory.entries
    val selected = categories.firstOrNull { it.routeValue == selectedRoute }
    val closePane = { selectedRoute = null }
    // 分类栏和系统返回走同一个退出流程，避免跳过网络、翻译草稿的放弃确认。
    val openOverview = detailPaneBackAction(selected, closePane)
    val listState = rememberLazyListState()
    ScrollToTopEffect(reselectKey) {
        if (selected != null) openOverview() else listState.animateScrollToItem(0)
    }
    Scaffold(
        snackbarHost = snackbarHost,
        containerColor = MaterialTheme.colorScheme.surface,
        // 沉浸式底部：底部 inset 置 0（内容直通系统导航栏），顶部保留状态栏避让（本页无 TopAppBar）
        contentWindowInsets = WindowInsets.statusBars,
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        SettingsPanes(
            activeCategory = selected,
            categories = categories,
            allowCategorySwitch = true,
            onSelect = { selectedRoute = it.routeValue },
            onOverview = openOverview,
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
        ) { twoPane, detailWidth ->
            if (selected != null) {
                Column(Modifier.fillMaxSize()) {
                    if (!twoPane) {
                        BackTopAppBar(title = stringResource(selected.titleRes), onBack = openOverview)
                    }
                    settingsPane(selected, closePane)
                }
                return@SettingsPanes
            }
            val fanboxTitle = "FANBOX"
            // 手机保留双列。双栏中按右侧实际宽度分列，避免窄平板上的入口标题被图标挤掉。
            val tileWidth = 156.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = if (twoPane) {
                ((detailWidth - Spacing.lg * 2 + Spacing.sm) / (tileWidth + Spacing.sm)).toInt().coerceIn(1, 3)
            } else 2
            val navBarBottomPadding = LocalNavBarBottomPadding.current
            val systemNavBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = if (twoPane) Spacing.md else Spacing.lg,
                    end = Spacing.lg,
                    bottom = Spacing.lg + navBarBottomPadding + systemNavBottomPadding,
                ),
            ) {
                // ── 账号信息 ──
                item(key = "account") {
                    SectionTitle(stringResource(Res.string.me_section_account))
                    account { showLogoutDialog = true }
                }

                item(key = "content") {
                    SectionSpacer()
                    SectionTitle(stringResource(Res.string.user_label_content))
                    val contentItems = listOf(
                        SettingsCardItem(Icons.Filled.Favorite, stringResource(Res.string.me_bookmarks_title), stringResource(Res.string.me_bookmarks_desc), accent = SettingAccentPink, onClick = { pages.openList(Feed.BOOKMARKS) }),
                        SettingsCardItem(Icons.Filled.History, stringResource(Res.string.history_title), stringResource(Res.string.me_history_desc), accent = SettingAccentBlue, onClick = { pages.openList(Feed.HISTORY) }),
                        SettingsCardItem(Icons.Filled.Schedule, stringResource(Res.string.read_later_title), stringResource(Res.string.me_read_later_desc), accent = SettingAccentOrange, onClick = { pages.openList(Feed.LATER) }),
                        SettingsCardItem(Icons.Filled.Notifications, stringResource(Res.string.me_watchlist_title), stringResource(Res.string.me_watchlist_desc), accent = SettingAccentGreen, onClick = { pages.openList(Feed.WATCH_NOVELS) }),
                        SettingsCardItem(Icons.Filled.Download, stringResource(Res.string.downloads_title), stringResource(Res.string.me_downloads_desc), accent = SettingAccentViolet, onClick = pages::openDownloads),
                        SettingsCardItem(Icons.Filled.Block, stringResource(Res.string.me_blocked_title), stringResource(Res.string.me_blocked_desc), accent = SettingAccentTeal, onClick = pages::openBlocked),
                    )
                    MeQuickGrid(items = contentItems, columns = columns)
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
                            onClick = { pages.openList(Feed.COMIC) },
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
                            onClick = { pages.openList(Feed.ARTICLES) },
                        ),
                    )
                    MeQuickGrid(items = ecoItems, columns = columns.coerceAtMost(2))
                }

                if (twoPane) return@LazyColumn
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
