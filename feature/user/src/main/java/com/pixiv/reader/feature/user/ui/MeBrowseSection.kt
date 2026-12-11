package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.NovelDefaultTab
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.common.config.WidgetSource
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet

@Composable
internal fun MeBrowseSection(
    hideR18: Boolean,
    hideAi: Boolean,
    appLockEnabled: Boolean,
    privacyScreenEnabled: Boolean,
    novelDefaultTab: NovelDefaultTab,
    novelDefaultLanguage: NovelLanguageFilter,
    viewerOrientation: ViewerOrientation,
    viewerVolumeKeyPaging: Boolean,
    thumbImageQuality: ThumbImageQuality,
    detailImageQuality: DetailImageQuality,
    defaultBookmarkPrivate: Boolean,
    followSortMode: FollowSortMode,
    clipboardLinkPrompt: Boolean,
    widgetSource: WidgetSource,
    widgetShowInfo: Boolean,
    autoWallpaperEnabled: Boolean,
    autoWallpaperSource: AutoWallpaperSource,
    autoWallpaperTarget: AutoWallpaperTarget,
    autoWallpaperInterval: AutoWallpaperInterval,
    autoWallpaperWifiOnly: Boolean,
    onSetHideR18: (Boolean) -> Unit,
    onSetHideAi: (Boolean) -> Unit,
    onSetAppLockEnabled: (Boolean) -> Unit,
    onSetPrivacyScreenEnabled: (Boolean) -> Unit,
    onSetNovelDefaultTab: (NovelDefaultTab) -> Unit,
    onSetNovelDefaultLanguage: (NovelLanguageFilter) -> Unit,
    onSetViewerOrientation: (ViewerOrientation) -> Unit,
    onSetViewerVolumeKeyPaging: (Boolean) -> Unit,
    onSetThumbImageQuality: (ThumbImageQuality) -> Unit,
    onSetDetailImageQuality: (DetailImageQuality) -> Unit,
    onSetDefaultBookmarkPrivate: (Boolean) -> Unit,
    onSetFollowSortMode: (FollowSortMode) -> Unit,
    onSetClipboardLinkPrompt: (Boolean) -> Unit,
    onSetWidgetSource: (WidgetSource) -> Unit,
    onSetWidgetShowInfo: (Boolean) -> Unit,
    onSetAutoWallpaperEnabled: (Boolean) -> Unit,
    onSetAutoWallpaperSource: (AutoWallpaperSource) -> Unit,
    onSetAutoWallpaperTarget: (AutoWallpaperTarget) -> Unit,
    onSetAutoWallpaperInterval: (AutoWallpaperInterval) -> Unit,
    onSetAutoWallpaperWifiOnly: (Boolean) -> Unit,
    onApplyWallpaperNow: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(R.string.me_settings_group_filter),
            icon = Icons.Filled.Shield,
            accent = SettingAccentPink,
        )
        MeGroupCard {
            MeSwitchRow(
                icon = Icons.Filled.Shield,
                title = stringResource(R.string.me_safe_mode_r18),
                subtitle = stringResource(R.string.me_safe_mode_r18_desc),
                checked = hideR18,
                accent = SettingAccentPink,
                onCheckedChange = onSetHideR18,
            )
            MeSwitchRow(
                icon = Icons.Filled.AutoAwesome,
                title = stringResource(R.string.me_hide_ai_works),
                subtitle = stringResource(R.string.me_hide_ai_works_desc),
                checked = hideAi,
                accent = SettingAccentAmber,
                onCheckedChange = onSetHideAi,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_viewer_follow),
            icon = Icons.Filled.ScreenRotation,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            MeSegmentedRow(
                icon = Icons.Filled.ScreenRotation,
                title = stringResource(R.string.me_viewer_orientation),
                selected = viewerOrientation,
                options = listOf(
                    ViewerOrientation.HORIZONTAL to R.string.me_viewer_orientation_horizontal,
                    ViewerOrientation.VERTICAL to R.string.me_viewer_orientation_vertical,
                    ViewerOrientation.SEAMLESS to R.string.me_viewer_orientation_seamless,
                ),
                accent = SettingAccentBlue,
                onSelect = onSetViewerOrientation,
            )
            MeSwitchRow(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                title = stringResource(R.string.me_viewer_volume_key_paging),
                subtitle = stringResource(R.string.me_viewer_volume_key_paging_desc),
                checked = viewerVolumeKeyPaging,
                accent = SettingAccentBlue,
                onCheckedChange = onSetViewerVolumeKeyPaging,
            )
            val sortOptions = listOf(
                FollowSortMode.FOLLOW_TIME to R.string.me_follow_sort_follow_time,
                FollowSortMode.NAME_ASC to R.string.me_follow_sort_name_asc,
                FollowSortMode.NAME_DESC to R.string.me_follow_sort_name_desc,
                FollowSortMode.LATEST_WORK to R.string.me_follow_sort_latest_work,
            )
            MeDropdownRow(
                icon = Icons.AutoMirrored.Filled.Sort,
                title = stringResource(R.string.me_follow_sort),
                currentValue = stringResource(sortOptions.first { it.first == followSortMode }.second),
                options = sortOptions,
                accent = SettingAccentTeal,
                onSelect = onSetFollowSortMode,
            )
            MeSwitchRow(
                icon = Icons.Filled.Favorite,
                title = stringResource(R.string.me_default_bookmark_private),
                subtitle = stringResource(R.string.me_default_bookmark_private_desc),
                checked = defaultBookmarkPrivate,
                accent = SettingAccentPink,
                onCheckedChange = onSetDefaultBookmarkPrivate,
            )
            MeSwitchRow(
                icon = Icons.Filled.ContentPaste,
                title = stringResource(R.string.me_clipboard_link_prompt),
                subtitle = stringResource(R.string.me_clipboard_link_prompt_desc),
                checked = clipboardLinkPrompt,
                accent = SettingAccentGreen,
                onCheckedChange = onSetClipboardLinkPrompt,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_image_quality),
            icon = Icons.Filled.HighQuality,
            accent = SettingAccentTeal,
        )
        MeGroupCard {
            MeSegmentedRow(
                icon = Icons.Filled.Image,
                title = stringResource(R.string.me_thumb_image_quality),
                subtitle = stringResource(R.string.me_thumb_image_quality_desc),
                selected = thumbImageQuality,
                options = listOf(
                    ThumbImageQuality.MEDIUM to R.string.me_thumb_quality_medium,
                    ThumbImageQuality.LARGE to R.string.me_thumb_quality_large,
                ),
                accent = SettingAccentTeal,
                onSelect = onSetThumbImageQuality,
            )
            MeSegmentedRow(
                icon = Icons.Filled.HighQuality,
                title = stringResource(R.string.me_detail_image_quality),
                subtitle = stringResource(R.string.me_detail_image_quality_desc),
                selected = detailImageQuality,
                options = listOf(
                    DetailImageQuality.LARGE to R.string.me_detail_quality_large,
                    DetailImageQuality.ORIGINAL_WIFI to R.string.me_detail_quality_original_wifi,
                    DetailImageQuality.ORIGINAL to R.string.me_detail_quality_original,
                ),
                accent = SettingAccentBlue,
                onSelect = onSetDetailImageQuality,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_novel),
            icon = Icons.AutoMirrored.Filled.MenuBook,
            accent = SettingAccentViolet,
        )
        MeGroupCard {
            MeSegmentedRow(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = stringResource(R.string.me_novel_default_tab),
                selected = novelDefaultTab,
                options = listOf(
                    NovelDefaultTab.RECOMMEND to R.string.me_novel_default_recommend,
                    NovelDefaultTab.FOLLOW to R.string.me_novel_default_follow,
                ),
                accent = SettingAccentViolet,
                onSelect = onSetNovelDefaultTab,
            )
            MeSegmentedRow(
                icon = Icons.Filled.Translate,
                title = stringResource(R.string.me_novel_default_language),
                subtitle = stringResource(R.string.me_novel_default_language_desc),
                selected = novelDefaultLanguage,
                options = listOf(
                    NovelLanguageFilter.ALL to R.string.me_novel_language_all,
                    NovelLanguageFilter.CHINESE to R.string.me_novel_language_chinese,
                    NovelLanguageFilter.JAPANESE to R.string.me_novel_language_japanese,
                ),
                accent = SettingAccentTeal,
                onSelect = onSetNovelDefaultLanguage,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_privacy),
            icon = Icons.Filled.Lock,
            accent = SettingAccentViolet,
        )
        MeGroupCard {
            MeSwitchRow(
                icon = Icons.Filled.Fingerprint,
                title = stringResource(R.string.me_app_lock_title),
                subtitle = stringResource(R.string.me_app_lock_desc),
                checked = appLockEnabled,
                accent = SettingAccentViolet,
                onCheckedChange = onSetAppLockEnabled,
            )
            MeSwitchRow(
                icon = Icons.Filled.VisibilityOff,
                title = stringResource(R.string.me_privacy_screen_title),
                subtitle = stringResource(R.string.me_privacy_screen_desc),
                checked = privacyScreenEnabled,
                accent = SettingAccentPink,
                onCheckedChange = onSetPrivacyScreenEnabled,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_desktop_wallpaper),
            icon = Icons.Filled.Wallpaper,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            val widgetSourceOptions = listOf(
                WidgetSource.DAILY_RANKING to R.string.me_widget_source_daily,
                WidgetSource.RECOMMENDED to R.string.me_widget_source_recommended,
                WidgetSource.FOLLOW_NEW to R.string.me_widget_source_follow,
                WidgetSource.MY_BOOKMARKS to R.string.me_widget_source_bookmarks,
            )
            MeDropdownRow(
                icon = Icons.Filled.Widgets,
                title = stringResource(R.string.me_widget_source),
                currentValue = stringResource(widgetSourceOptions.first { it.first == widgetSource }.second),
                options = widgetSourceOptions,
                accent = SettingAccentBlue,
                onSelect = onSetWidgetSource,
            )
            MeSwitchRow(
                icon = Icons.Filled.Image,
                title = stringResource(R.string.me_widget_show_info),
                subtitle = stringResource(R.string.me_widget_show_info_desc),
                checked = widgetShowInfo,
                accent = SettingAccentTeal,
                onCheckedChange = onSetWidgetShowInfo,
            )
            MeSwitchRow(
                icon = Icons.Filled.Wallpaper,
                title = stringResource(R.string.me_auto_wallpaper),
                subtitle = stringResource(R.string.me_auto_wallpaper_desc),
                checked = autoWallpaperEnabled,
                accent = SettingAccentGreen,
                onCheckedChange = onSetAutoWallpaperEnabled,
            )
            if (autoWallpaperEnabled) {
                val wallpaperSourceOptions = listOf(
                    AutoWallpaperSource.DAILY_RANKING to R.string.me_widget_source_daily,
                    AutoWallpaperSource.RECOMMENDED to R.string.me_widget_source_recommended,
                    AutoWallpaperSource.MY_BOOKMARKS to R.string.me_widget_source_bookmarks,
                )
                MeDropdownRow(
                    icon = Icons.Filled.Image,
                    title = stringResource(R.string.me_auto_wallpaper_source),
                    currentValue = stringResource(wallpaperSourceOptions.first { it.first == autoWallpaperSource }.second),
                    options = wallpaperSourceOptions,
                    accent = SettingAccentGreen,
                    onSelect = onSetAutoWallpaperSource,
                )
                MeSegmentedRow(
                    icon = Icons.Filled.Smartphone,
                    title = stringResource(R.string.me_auto_wallpaper_target),
                    selected = autoWallpaperTarget,
                    options = listOf(
                        AutoWallpaperTarget.BOTH to R.string.me_auto_wallpaper_target_both,
                        AutoWallpaperTarget.HOME to R.string.me_auto_wallpaper_target_home,
                        AutoWallpaperTarget.LOCK to R.string.me_auto_wallpaper_target_lock,
                    ),
                    accent = SettingAccentBlue,
                    onSelect = onSetAutoWallpaperTarget,
                )
                MeSegmentedRow(
                    icon = Icons.Filled.Schedule,
                    title = stringResource(R.string.me_auto_wallpaper_interval),
                    selected = autoWallpaperInterval,
                    options = listOf(
                        AutoWallpaperInterval.HOURS_6 to R.string.me_auto_wallpaper_interval_6h,
                        AutoWallpaperInterval.HOURS_12 to R.string.me_auto_wallpaper_interval_12h,
                        AutoWallpaperInterval.HOURS_24 to R.string.me_auto_wallpaper_interval_24h,
                    ),
                    accent = SettingAccentTeal,
                    onSelect = onSetAutoWallpaperInterval,
                )
                MeSwitchRow(
                    icon = Icons.Filled.Wifi,
                    title = stringResource(R.string.me_auto_wallpaper_wifi_only),
                    subtitle = stringResource(R.string.me_auto_wallpaper_wifi_only_desc),
                    checked = autoWallpaperWifiOnly,
                    accent = SettingAccentAmber,
                    onCheckedChange = onSetAutoWallpaperWifiOnly,
                )
                MeRow(
                    icon = Icons.Filled.Refresh,
                    title = stringResource(R.string.me_auto_wallpaper_run_now),
                    subtitle = stringResource(R.string.me_auto_wallpaper_run_now_desc),
                    accent = SettingAccentGreen,
                    trailing = { MeArrowTrailing() },
                    onClick = onApplyWallpaperNow,
                )
            }
        }
    }
}

@Composable
internal fun viewerOrientationLabel(orientation: ViewerOrientation): String = stringResource(
    when (orientation) {
        ViewerOrientation.HORIZONTAL -> R.string.me_viewer_orientation_horizontal
        ViewerOrientation.VERTICAL -> R.string.me_viewer_orientation_vertical
        ViewerOrientation.SEAMLESS -> R.string.me_viewer_orientation_seamless
    },
)

@Composable
internal fun followSortModeLabel(mode: FollowSortMode): String = stringResource(
    when (mode) {
        FollowSortMode.FOLLOW_TIME -> R.string.me_follow_sort_follow_time
        FollowSortMode.NAME_ASC -> R.string.me_follow_sort_name_asc
        FollowSortMode.NAME_DESC -> R.string.me_follow_sort_name_desc
        FollowSortMode.LATEST_WORK -> R.string.me_follow_sort_latest_work
    },
)
