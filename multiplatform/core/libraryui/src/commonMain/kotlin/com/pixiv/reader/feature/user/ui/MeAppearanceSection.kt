package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Dock
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import kotlin.math.roundToInt
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/**
 * 语言切换必须等落盘完成（onSetAppLanguage 回调）才能重建 Activity，否则异步写入会被取消。
 */
@Composable
fun MeAppearanceSection(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    colorStyleEnabled: Boolean,
    bottomNavBarStyle: BottomNavBarStyle,
    fontScale: Float,
    fontFollowsSystem: Boolean,
    waterfallColumnsPortrait: Int,
    waterfallColumnsLandscape: Int,
    illustCompactCard: Boolean,
    appLanguage: String,
    switchingLanguage: Boolean,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: ((Boolean) -> Unit)?,
    onSetColorStyleEnabled: (Boolean) -> Unit,
    onSetBottomNavBarStyle: (BottomNavBarStyle) -> Unit,
    onSetFontScale: (Float) -> Unit,
    onSetFontFollowsSystem: (Boolean) -> Unit,
    onSetWaterfallColumnsPortrait: (Int) -> Unit,
    onSetWaterfallColumnsLandscape: (Int) -> Unit,
    onSetIllustCompactCard: (Boolean) -> Unit,
    onSetAppLanguage: (String, () -> Unit) -> Unit,
    onLanguageApplied: () -> Unit,
    onOpenAppearanceSetup: (() -> Unit)? = {},
    migrateFontScale: Boolean = true,
) {
    val selectedFontScale = snapAppearanceFontScale(fontScale)
    // 将旧版滑块写入的档间值迁到最近的档位，使预览与实际字号一致。
    LaunchedEffect(fontScale, selectedFontScale, fontFollowsSystem) {
        if (migrateFontScale && !fontFollowsSystem && fontScale != selectedFontScale) onSetFontScale(selectedFontScale)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_theme),
            icon = Icons.Filled.Palette,
            accent = SettingAccentViolet,
        )
        MeGroupCard {
            if (onOpenAppearanceSetup != null) MeRow(
                icon = Icons.Filled.Style,
                title = stringResource(Res.string.me_appearance_setup_wizard),
                subtitle = stringResource(Res.string.me_appearance_setup_wizard_desc),
                accent = SettingAccentViolet,
                trailing = { MeArrowTrailing() },
                onClick = onOpenAppearanceSetup,
            )
            val themeModes = listOf(
                ThemeMode.FOLLOW_SYSTEM to Res.string.me_follow_system,
                ThemeMode.LIGHT to Res.string.me_theme_light,
                ThemeMode.DARK to Res.string.me_theme_dark,
            )
            MeSegmentedRow(
                icon = Icons.Filled.Palette,
                title = stringResource(Res.string.me_theme_mode),
                selected = themeMode,
                options = themeModes,
                accent = SettingAccentViolet,
                onSelect = onSetThemeMode,
            )
            if (onSetDynamicColor != null) MeSwitchRow(
                icon = Icons.Filled.AutoAwesome,
                title = stringResource(Res.string.me_dynamic_color),
                subtitle = stringResource(Res.string.me_dynamic_color_desc),
                checked = dynamicColor,
                accent = SettingAccentPink,
                onCheckedChange = onSetDynamicColor,
            )
            // 关闭时全 App 图标/空态/徽标回退主题单色（各组件经 resolveAccent 解析）
            MeSwitchRow(
                icon = Icons.Filled.ColorLens,
                title = stringResource(Res.string.me_color_style),
                subtitle = stringResource(Res.string.me_color_style_desc),
                checked = colorStyleEnabled,
                accent = SettingAccentViolet,
                onCheckedChange = onSetColorStyleEnabled,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_layout_cards),
            icon = Icons.Filled.GridView,
            accent = SettingAccentTeal,
        )
        MeGroupCard {
            // 仅手机端生效（平板为左侧栏）
            val navBarStyles = listOf(
                BottomNavBarStyle.DOCKED to Res.string.me_nav_bar_style_docked,
                BottomNavBarStyle.FLOATING_CAPSULE to Res.string.me_nav_bar_style_floating,
            )
            MeSegmentedRow(
                icon = Icons.Filled.Dock,
                title = stringResource(Res.string.me_nav_bar_style),
                subtitle = stringResource(Res.string.me_nav_bar_style_desc),
                selected = bottomNavBarStyle,
                options = navBarStyles,
                accent = SettingAccentOrange,
                onSelect = onSetBottomNavBarStyle,
            )
            MeSegmentedRow(
                icon = Icons.Filled.GridView,
                title = stringResource(Res.string.me_waterfall_columns_portrait),
                selected = waterfallColumnsPortrait,
                options = listOf(
                    0 to Res.string.me_waterfall_columns_auto,
                    2 to Res.string.me_waterfall_columns_2,
                    3 to Res.string.me_waterfall_columns_3,
                    4 to Res.string.me_waterfall_columns_4,
                ),
                accent = SettingAccentTeal,
                onSelect = onSetWaterfallColumnsPortrait,
            )
            MeSegmentedRow(
                icon = Icons.Filled.TabletAndroid,
                title = stringResource(Res.string.me_waterfall_columns_landscape),
                selected = waterfallColumnsLandscape,
                options = listOf(
                    0 to Res.string.me_waterfall_columns_auto,
                    3 to Res.string.me_waterfall_columns_3,
                    4 to Res.string.me_waterfall_columns_4,
                    5 to Res.string.me_waterfall_columns_5,
                ),
                accent = SettingAccentBlue,
                onSelect = onSetWaterfallColumnsLandscape,
            )
            MeSwitchRow(
                icon = Icons.Filled.PhotoSizeSelectLarge,
                title = stringResource(Res.string.me_illust_compact_card),
                subtitle = stringResource(Res.string.me_illust_compact_card_desc),
                checked = illustCompactCard,
                accent = SettingAccentPink,
                onCheckedChange = onSetIllustCompactCard,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_text_language),
            icon = Icons.Filled.FormatSize,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            MeSwitchRow(
                icon = Icons.Filled.FormatSize,
                title = stringResource(Res.string.me_font_follow_system),
                subtitle = stringResource(Res.string.me_font_follow_system_desc),
                checked = fontFollowsSystem,
                accent = SettingAccentBlue,
                onCheckedChange = onSetFontFollowsSystem,
            )
            if (!fontFollowsSystem) {
                MeRow(
                    icon = Icons.Filled.FormatSize,
                    title = stringResource(Res.string.me_font_scale),
                    subtitle = stringResource(Res.string.me_font_scale_desc),
                    accent = SettingAccentBlue,
                    trailing = {
                        Text(
                            text = "${(selectedFontScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                )
                Slider(
                    value = selectedFontScale,
                    onValueChange = { onSetFontScale(snapAppearanceFontScale(it)) },
                    valueRange = 0.8f..1.3f,
                    steps = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
                )
            }
            MeDropdownRow(
                icon = Icons.Filled.Translate,
                title = stringResource(Res.string.me_language),
                currentValue = appearanceLanguageLabel(appLanguage),
                options = LANG_OPTIONS,
                accent = SettingAccentTeal,
                onSelect = { value ->
                    // 切换中/同值不重复触发
                    if (!switchingLanguage && appLanguage != value) {
                        onSetAppLanguage(value, onLanguageApplied)
                    }
                },
            )
        }
    }
}

private fun snapAppearanceFontScale(value: Float): Float {
    // 异常偏好值回到 100%，避免 NaN 转整数时抛出异常。
    if (!value.isFinite()) return 1f
    return (value * 10).roundToInt().coerceIn(8, 13) / 10f
}

/** 语言选项按本地名显示（与系统语言设置一致），不跟随界面语言翻译。 */
private val LANG_OPTIONS = listOf(
    AppLanguage.SYSTEM to Res.string.me_follow_system,
    AppLanguage.ZH to Res.string.me_language_chinese,
    AppLanguage.ZH_TW to Res.string.me_language_chinese_traditional,
    AppLanguage.EN to Res.string.me_language_english,
    AppLanguage.JA to Res.string.core_language_japanese,
)

@Composable
fun appearanceLanguageLabel(value: String): String =
    stringResource(LANG_OPTIONS.firstOrNull { it.first == value }?.second ?: Res.string.me_follow_system)

@Composable
fun themeModeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.FOLLOW_SYSTEM -> Res.string.me_follow_system
        ThemeMode.LIGHT -> Res.string.me_theme_light
        ThemeMode.DARK -> Res.string.me_theme_dark
    },
)
