package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.NovelDefaultTab
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun MeBrowseSection(
    novelDefaultTab: NovelDefaultTab,
    novelDefaultLanguage: NovelLanguageFilter,
    viewerOrientation: ViewerOrientation,
    viewerVolumeKeyPaging: Boolean,
    viewerTapPaging: Boolean,
    thumbImageQuality: ThumbImageQuality,
    detailImageQuality: DetailImageQuality,
    defaultBookmarkPrivate: Boolean,
    doubleTapBookmark: Boolean,
    followSortMode: FollowSortMode,
    clipboardLinkPrompt: Boolean,
    onSetNovelDefaultTab: (NovelDefaultTab) -> Unit,
    onSetNovelDefaultLanguage: (NovelLanguageFilter) -> Unit,
    onSetViewerOrientation: (ViewerOrientation) -> Unit,
    onSetViewerVolumeKeyPaging: ((Boolean) -> Unit)?,
    onSetViewerTapPaging: (Boolean) -> Unit,
    onSetThumbImageQuality: (ThumbImageQuality) -> Unit,
    onSetDetailImageQuality: (DetailImageQuality) -> Unit,
    onSetDefaultBookmarkPrivate: (Boolean) -> Unit,
    onSetDoubleTapBookmark: (Boolean) -> Unit,
    onSetFollowSortMode: (FollowSortMode) -> Unit,
    onSetClipboardLinkPrompt: ((Boolean) -> Unit)?,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_viewer),
            icon = Icons.Filled.ScreenRotation,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            MeSegmentedRow(
                icon = Icons.Filled.ScreenRotation,
                title = stringResource(Res.string.me_viewer_orientation),
                selected = viewerOrientation,
                options = listOf(
                    ViewerOrientation.HORIZONTAL to Res.string.me_viewer_orientation_horizontal,
                    ViewerOrientation.VERTICAL to Res.string.me_viewer_orientation_vertical,
                    ViewerOrientation.SEAMLESS to Res.string.me_viewer_orientation_seamless,
                ),
                accent = SettingAccentBlue,
                onSelect = onSetViewerOrientation,
            )
            if (onSetViewerVolumeKeyPaging != null) MeSwitchRow(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                title = stringResource(Res.string.me_viewer_volume_key_paging),
                subtitle = stringResource(Res.string.me_viewer_volume_key_paging_desc),
                checked = viewerVolumeKeyPaging,
                accent = SettingAccentBlue,
                onCheckedChange = onSetViewerVolumeKeyPaging,
            )
            MeSwitchRow(
                icon = Icons.Filled.TouchApp,
                title = stringResource(Res.string.me_viewer_tap_paging),
                subtitle = stringResource(Res.string.me_viewer_tap_paging_desc),
                checked = viewerTapPaging,
                accent = SettingAccentBlue,
                onCheckedChange = onSetViewerTapPaging,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_image_quality),
            icon = Icons.Filled.HighQuality,
            accent = SettingAccentTeal,
        )
        MeGroupCard {
            MeSegmentedRow(
                icon = Icons.Filled.Image,
                title = stringResource(Res.string.me_thumb_image_quality),
                subtitle = stringResource(Res.string.me_thumb_image_quality_desc),
                selected = thumbImageQuality,
                options = listOf(
                    ThumbImageQuality.MEDIUM to Res.string.me_thumb_quality_medium,
                    ThumbImageQuality.LARGE to Res.string.me_thumb_quality_large,
                ),
                accent = SettingAccentTeal,
                onSelect = onSetThumbImageQuality,
            )
            MeSegmentedRow(
                icon = Icons.Filled.HighQuality,
                title = stringResource(Res.string.me_detail_image_quality),
                subtitle = stringResource(Res.string.me_detail_image_quality_desc),
                selected = detailImageQuality,
                options = listOf(
                    DetailImageQuality.LARGE to Res.string.me_detail_quality_large,
                    DetailImageQuality.ORIGINAL_WIFI to Res.string.me_detail_quality_original_wifi,
                    DetailImageQuality.ORIGINAL to Res.string.me_detail_quality_original,
                ),
                accent = SettingAccentBlue,
                onSelect = onSetDetailImageQuality,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_novel),
            icon = Icons.AutoMirrored.Filled.MenuBook,
            accent = SettingAccentViolet,
        )
        MeGroupCard {
            MeSegmentedRow(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = stringResource(Res.string.me_novel_default_tab),
                selected = novelDefaultTab,
                options = listOf(
                    NovelDefaultTab.RECOMMEND to Res.string.me_novel_default_recommend,
                    NovelDefaultTab.FOLLOW to Res.string.me_novel_default_follow,
                ),
                accent = SettingAccentViolet,
                onSelect = onSetNovelDefaultTab,
            )
            MeSegmentedRow(
                icon = Icons.Filled.Translate,
                title = stringResource(Res.string.me_novel_default_language),
                subtitle = stringResource(Res.string.me_novel_default_language_desc),
                selected = novelDefaultLanguage,
                options = listOf(
                    NovelLanguageFilter.ALL to Res.string.user_label_all,
                    NovelLanguageFilter.CHINESE to Res.string.me_novel_language_chinese,
                    NovelLanguageFilter.JAPANESE to Res.string.me_novel_language_japanese,
                ),
                accent = SettingAccentTeal,
                onSelect = onSetNovelDefaultLanguage,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_interaction),
            icon = Icons.Filled.Tune,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            val sortOptions = listOf(
                FollowSortMode.FOLLOW_TIME to Res.string.me_follow_sort_follow_time,
                FollowSortMode.NAME_ASC to Res.string.me_follow_sort_name_asc,
                FollowSortMode.NAME_DESC to Res.string.me_follow_sort_name_desc,
                FollowSortMode.LATEST_WORK to Res.string.me_follow_sort_latest_work,
            )
            MeDropdownRow(
                icon = Icons.AutoMirrored.Filled.Sort,
                title = stringResource(Res.string.me_follow_sort),
                currentValue = stringResource(sortOptions.first { it.first == followSortMode }.second),
                options = sortOptions,
                accent = SettingAccentTeal,
                onSelect = onSetFollowSortMode,
            )
            MeSwitchRow(
                icon = Icons.Filled.Favorite,
                title = stringResource(Res.string.me_default_bookmark_private),
                subtitle = stringResource(Res.string.me_default_bookmark_private_desc),
                checked = defaultBookmarkPrivate,
                accent = SettingAccentPink,
                onCheckedChange = onSetDefaultBookmarkPrivate,
            )
            MeSwitchRow(
                icon = Icons.Filled.TouchApp,
                title = stringResource(Res.string.me_double_tap_bookmark),
                subtitle = stringResource(Res.string.me_double_tap_bookmark_desc),
                checked = doubleTapBookmark,
                accent = SettingAccentPink,
                onCheckedChange = onSetDoubleTapBookmark,
            )
            if (onSetClipboardLinkPrompt != null) MeSwitchRow(
                icon = Icons.Filled.ContentPaste,
                title = stringResource(Res.string.me_clipboard_link_prompt),
                subtitle = stringResource(Res.string.me_clipboard_link_prompt_desc),
                checked = clipboardLinkPrompt,
                accent = SettingAccentGreen,
                onCheckedChange = onSetClipboardLinkPrompt,
            )
        }
    }
}

@Composable
fun viewerOrientationLabel(orientation: ViewerOrientation): String = stringResource(
    when (orientation) {
        ViewerOrientation.HORIZONTAL -> Res.string.me_viewer_orientation_horizontal
        ViewerOrientation.VERTICAL -> Res.string.me_viewer_orientation_vertical
        ViewerOrientation.SEAMLESS -> Res.string.me_viewer_orientation_seamless
    },
)

@Composable
fun followSortModeLabel(mode: FollowSortMode): String = stringResource(
    when (mode) {
        FollowSortMode.FOLLOW_TIME -> Res.string.me_follow_sort_follow_time
        FollowSortMode.NAME_ASC -> Res.string.me_follow_sort_name_asc
        FollowSortMode.NAME_DESC -> Res.string.me_follow_sort_name_desc
        FollowSortMode.LATEST_WORK -> Res.string.me_follow_sort_latest_work
    },
)
