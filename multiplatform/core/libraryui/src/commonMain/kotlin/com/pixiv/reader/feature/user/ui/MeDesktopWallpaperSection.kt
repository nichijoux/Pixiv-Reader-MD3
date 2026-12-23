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
    widgetSource: WidgetSource,
    widgetShowInfo: Boolean,
    autoWallpaperEnabled: Boolean,
    autoWallpaperSource: AutoWallpaperSource,
    autoWallpaperTarget: AutoWallpaperTarget,
    autoWallpaperInterval: AutoWallpaperInterval,
    autoWallpaperWifiOnly: Boolean,
    onSetWidgetSource: ((WidgetSource) -> Unit)?,
    onSetWidgetShowInfo: ((Boolean) -> Unit)?,
    onSetAutoWallpaperEnabled: (Boolean) -> Unit,
    onSetAutoWallpaperSource: (AutoWallpaperSource) -> Unit,
    onSetAutoWallpaperTarget: ((AutoWallpaperTarget) -> Unit)?,
    onSetAutoWallpaperInterval: (AutoWallpaperInterval) -> Unit,
    onSetAutoWallpaperWifiOnly: (Boolean) -> Unit,
    onApplyWallpaperNow: () -> Unit,
    unavailableReason: String? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (onSetWidgetSource != null && onSetWidgetShowInfo != null) {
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
                    currentValue = stringResource(widgetSourceOptions.first { it.first == widgetSource }.second),
                    options = widgetSourceOptions,
                    accent = SettingAccentBlue,
                    onSelect = onSetWidgetSource,
                )
                MeSwitchRow(
                    icon = Icons.Filled.Image,
                    title = stringResource(Res.string.me_widget_show_info),
                    subtitle = stringResource(Res.string.me_widget_show_info_desc),
                    checked = widgetShowInfo,
                    accent = SettingAccentTeal,
                    onCheckedChange = onSetWidgetShowInfo,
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
                enabled = unavailableReason == null || autoWallpaperEnabled,
                checked = autoWallpaperEnabled,
                accent = SettingAccentGreen,
                onCheckedChange = onSetAutoWallpaperEnabled,
            )
            if (autoWallpaperEnabled && unavailableReason == null) {
                val wallpaperSourceOptions = listOf(
                    AutoWallpaperSource.DAILY_RANKING to Res.string.me_widget_source_daily,
                    AutoWallpaperSource.RECOMMENDED to Res.string.me_widget_source_recommended,
                    AutoWallpaperSource.MY_BOOKMARKS to Res.string.me_bookmarks_title,
                )
                MeDropdownRow(
                    icon = Icons.Filled.Image,
                    title = stringResource(Res.string.me_auto_wallpaper_source),
                    currentValue = stringResource(wallpaperSourceOptions.first { it.first == autoWallpaperSource }.second),
                    options = wallpaperSourceOptions,
                    accent = SettingAccentGreen,
                    onSelect = onSetAutoWallpaperSource,
                )
                if (onSetAutoWallpaperTarget != null) {
                    MeSegmentedRow(
                        icon = Icons.Filled.Smartphone,
                        title = stringResource(Res.string.me_auto_wallpaper_target),
                        selected = autoWallpaperTarget,
                        options = listOf(
                            AutoWallpaperTarget.BOTH to Res.string.me_auto_wallpaper_target_both,
                            AutoWallpaperTarget.HOME to Res.string.me_auto_wallpaper_target_home,
                            AutoWallpaperTarget.LOCK to Res.string.me_auto_wallpaper_target_lock,
                        ),
                        accent = SettingAccentBlue,
                        onSelect = onSetAutoWallpaperTarget,
                    )
                }
                MeSegmentedRow(
                    icon = Icons.Filled.Schedule,
                    title = stringResource(Res.string.me_auto_wallpaper_interval),
                    selected = autoWallpaperInterval,
                    options = listOf(
                        AutoWallpaperInterval.HOURS_6 to Res.string.me_auto_wallpaper_interval_6h,
                        AutoWallpaperInterval.HOURS_12 to Res.string.me_auto_wallpaper_interval_12h,
                        AutoWallpaperInterval.HOURS_24 to Res.string.me_auto_wallpaper_interval_24h,
                    ),
                    accent = SettingAccentTeal,
                    onSelect = onSetAutoWallpaperInterval,
                )
                MeSwitchRow(
                    icon = Icons.Filled.Wifi,
                    title = stringResource(Res.string.me_auto_wallpaper_wifi_only),
                    subtitle = stringResource(Res.string.me_auto_wallpaper_wifi_only_desc),
                    checked = autoWallpaperWifiOnly,
                    accent = SettingAccentAmber,
                    onCheckedChange = onSetAutoWallpaperWifiOnly,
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
