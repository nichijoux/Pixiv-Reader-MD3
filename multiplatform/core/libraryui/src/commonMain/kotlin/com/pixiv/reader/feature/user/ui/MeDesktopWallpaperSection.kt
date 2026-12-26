package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot as SettingsChange
import com.pixiv.reader.core.datastore.SettingsSnapshot
import com.pixiv.reader.feature.user.state.SettingsEditor
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.WidgetSource
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun MeDesktopWallpaperSection(
    settings: SettingsSnapshot,
    editor: SettingsEditor,
    widgets: Boolean = false,
    chooseTarget: Boolean = false,
    requestEnable: (() -> Unit)? = null,
    onApplyWallpaperNow: () -> Unit,
    unavailableReason: String? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (widgets) {
            SectionTitle(
                text = stringResource(Res.string.me_settings_group_widget),
                icon = Icons.Filled.Widgets,
                accent = SettingAccentBlue,
            )
            MeGroupCard {
                val widgetSourceOptions = listOf(
                    WidgetSource.DAILY_RANKING to Res.string.me_widget_source_daily,
                    WidgetSource.RECOMMENDED to Res.string.me_widget_source_recommended,
                    WidgetSource.FOLLOW_NEW to Res.string.me_widget_source_follow,
                    WidgetSource.MY_BOOKMARKS to Res.string.me_bookmarks_title,
                )
                MeDropdownRow(
                    icon = Icons.Filled.Widgets,
                    title = stringResource(Res.string.me_widget_source),
                    currentValue = stringResource(widgetSourceOptions.first { it.first == settings.widgetSource }.second),
                    options = widgetSourceOptions,
                    accent = SettingAccentBlue,
                    onSelect = { editor.save(SettingsChange(widgetSource = it.value)) },
                )
                MeSwitchRow(
                    icon = Icons.Filled.Image,
                    title = stringResource(Res.string.me_widget_show_info),
                    subtitle = stringResource(Res.string.me_widget_show_info_desc),
                    checked = settings.widgetShowInfo,
                    accent = SettingAccentTeal,
                    onCheckedChange = { editor.save(SettingsChange(widgetShowInfo = it)) },
                )
            }

            SectionSpacer()
        }
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_auto_wallpaper),
            icon = Icons.Filled.Wallpaper,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            MeSwitchRow(
                icon = Icons.Filled.Wallpaper,
                title = stringResource(Res.string.me_auto_wallpaper),
                subtitle = unavailableReason ?: stringResource(Res.string.me_auto_wallpaper_desc),
                enabled = unavailableReason == null || settings.wallpaperEnabled,
                checked = settings.wallpaperEnabled,
                accent = SettingAccentGreen,
                onCheckedChange = { enabled ->
                    if (enabled && requestEnable != null) requestEnable()
                    else editor.save(SettingsChange(autoWallpaperEnabled = enabled))
                },
            )
            if (settings.wallpaperEnabled && unavailableReason == null) {
                val wallpaperSourceOptions = listOf(
                    AutoWallpaperSource.DAILY_RANKING to Res.string.me_widget_source_daily,
                    AutoWallpaperSource.RECOMMENDED to Res.string.me_widget_source_recommended,
                    AutoWallpaperSource.MY_BOOKMARKS to Res.string.me_bookmarks_title,
                )
                MeDropdownRow(
                    icon = Icons.Filled.Image,
                    title = stringResource(Res.string.me_auto_wallpaper_source),
                    currentValue = stringResource(wallpaperSourceOptions.first { it.first == settings.wallpaperSource }.second),
                    options = wallpaperSourceOptions,
                    accent = SettingAccentGreen,
                    onSelect = { editor.save(SettingsChange(autoWallpaperSource = it.value)) },
                )
                if (chooseTarget) {
                    MeSegmentedRow(
                        icon = Icons.Filled.Smartphone,
                        title = stringResource(Res.string.me_auto_wallpaper_target),
                        selected = settings.wallpaperTarget,
                        options = listOf(
                            AutoWallpaperTarget.BOTH to Res.string.me_auto_wallpaper_target_both,
                            AutoWallpaperTarget.HOME to Res.string.me_auto_wallpaper_target_home,
                            AutoWallpaperTarget.LOCK to Res.string.me_auto_wallpaper_target_lock,
                        ),
                        accent = SettingAccentBlue,
                        onSelect = { editor.save(SettingsChange(autoWallpaperTarget = it.value)) },
                    )
                }
                MeSegmentedRow(
                    icon = Icons.Filled.Schedule,
                    title = stringResource(Res.string.me_auto_wallpaper_interval),
                    selected = settings.wallpaperInterval,
                    options = listOf(
                        AutoWallpaperInterval.HOURS_6 to Res.string.me_auto_wallpaper_interval_6h,
                        AutoWallpaperInterval.HOURS_12 to Res.string.me_auto_wallpaper_interval_12h,
                        AutoWallpaperInterval.HOURS_24 to Res.string.me_auto_wallpaper_interval_24h,
                    ),
                    accent = SettingAccentTeal,
                    onSelect = { editor.save(SettingsChange(autoWallpaperInterval = it.value)) },
                )
                MeSwitchRow(
                    icon = Icons.Filled.Wifi,
                    title = stringResource(Res.string.me_auto_wallpaper_wifi_only),
                    subtitle = stringResource(Res.string.me_auto_wallpaper_wifi_only_desc),
                    checked = settings.wallpaperUnmetered,
                    accent = SettingAccentAmber,
                    onCheckedChange = { editor.save(SettingsChange(autoWallpaperWifiOnly = it)) },
                )
                MeRow(
                    icon = Icons.Filled.Refresh,
                    title = stringResource(Res.string.me_auto_wallpaper_run_now),
                    subtitle = stringResource(Res.string.me_auto_wallpaper_run_now_desc),
                    accent = SettingAccentGreen,
                    trailing = { MeArrowTrailing() },
                    onClick = onApplyWallpaperNow,
                )
            }
        }
    }
}

@Composable
fun widgetSourceLabel(source: WidgetSource): String = stringResource(
    when (source) {
        WidgetSource.DAILY_RANKING -> Res.string.me_widget_source_daily
        WidgetSource.RECOMMENDED -> Res.string.me_widget_source_recommended
        WidgetSource.FOLLOW_NEW -> Res.string.me_widget_source_follow
        WidgetSource.MY_BOOKMARKS -> Res.string.me_bookmarks_title
    },
)

@Composable
fun autoWallpaperIntervalLabel(interval: AutoWallpaperInterval): String = stringResource(
    when (interval) {
        AutoWallpaperInterval.HOURS_6 -> Res.string.me_auto_wallpaper_interval_6h
        AutoWallpaperInterval.HOURS_12 -> Res.string.me_auto_wallpaper_interval_12h
        AutoWallpaperInterval.HOURS_24 -> Res.string.me_auto_wallpaper_interval_24h
    },
)
