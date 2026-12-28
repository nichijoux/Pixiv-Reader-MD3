package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.state.ReaderFontSizeRange
import com.pixiv.reader.feature.reader.state.ReaderPrefsState
import com.pixiv.reader.feature.reader.state.stepReaderFontSize
import kotlin.math.roundToInt
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private enum class ReaderSettingsTab(val labelRes: UiStringId) {
    APPEARANCE(Res.string.reader_settings_tab_appearance),
    TYPOGRAPHY(Res.string.reader_settings_section_typography),
}

// 手动亮度区间 0.05..0.99（1.0 保留为兼容旧偏好的系统自动亮度哨兵值）
internal const val READER_BRIGHTNESS_MAX_MANUAL = 0.99f
internal val ReaderManualBrightnessRange = 0.05f..READER_BRIGHTNESS_MAX_MANUAL

@Composable
fun ReaderSettingsPanel(
    prefs: ReaderPrefsState,
    effectiveTheme: ReaderThemeMode,
    themeColors: ReaderThemeColors,
    showChineseConvert: Boolean,
    enabled: Boolean,
    onChineseConvertChange: (Int) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onSliderFinished: () -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onFontFamilyChange: (String) -> Unit,
    onFontWeightChange: (Int) -> Unit,
    onParagraphIndentChange: (Int) -> Unit,
    onParagraphSpacingChange: (Float) -> Unit,
    onLetterSpacingChange: (Float) -> Unit,
    onThemeChange: (ReaderThemeMode) -> Unit,
    onPageModeChange: (ReaderPageMode) -> Unit,
    onDualPageModeChange: (ReaderDualPageMode) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onFollowSystemChange: (Boolean) -> Unit,
    onVolumeKeyPagingChange: ((Boolean) -> Unit)?,
    onResetTypography: () -> Unit,
    onImportFont: () -> Unit,
    onClearFont: () -> Unit,
) {
    DisposableEffect(onSliderFinished) { onDispose(onSliderFinished) }
    var selectedTab by remember { mutableStateOf(ReaderSettingsTab.APPEARANCE) }
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    ReaderScopedTheme(themeColors) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.mdPlus, vertical = Spacing.smPlus),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Text(
                    text = stringResource(Res.string.reader_settings_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = themeColors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PillSegmentedRow(
                    options = ReaderSettingsTab.entries.map { it to it.labelRes },
                    selected = selectedTab,
                    onSelect = { if (enabled) selectedTab = it },
                    optionEnabled = { enabled },
                    modifier = Modifier.width(148.dp),
                )
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = themeColors.divider,
                modifier = Modifier.padding(horizontal = Spacing.md),
            )
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(animationSpec = fadeSpec) togetherWith fadeOut(animationSpec = fadeSpec)
                },
                label = "readerSettingsTabContent",
            ) { tab ->
                when (tab) {
                    ReaderSettingsTab.APPEARANCE -> AppearanceTabContent(
                        onSliderFinished = onSliderFinished,
                        prefs = prefs,
                        effectiveTheme = effectiveTheme,
                        themeColors = themeColors,
                        enabled = enabled,
                        onBrightnessChange = onBrightnessChange,
                        onFontSizeChange = onFontSizeChange,
                        onThemeChange = onThemeChange,
                        onFollowSystemChange = onFollowSystemChange,
                        onPageModeChange = onPageModeChange,
                        onVolumeKeyPagingChange = onVolumeKeyPagingChange,
                    )

                    ReaderSettingsTab.TYPOGRAPHY -> TypographyTabContent(
                        onSliderFinished = onSliderFinished,
                        prefs = prefs,
                        themeColors = themeColors,
                        showChineseConvert = showChineseConvert,
                        enabled = enabled,
                        onFontFamilyChange = onFontFamilyChange,
                        onFontWeightChange = onFontWeightChange,
                        onParagraphIndentChange = onParagraphIndentChange,
                        onParagraphSpacingChange = onParagraphSpacingChange,
                        onLineHeightChange = onLineHeightChange,
                        onLetterSpacingChange = onLetterSpacingChange,
                        onDualPageModeChange = onDualPageModeChange,
                        onChineseConvertChange = onChineseConvertChange,
                        onResetTypography = onResetTypography,
                        onImportFont = onImportFont,
                        onClearFont = onClearFont,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppearanceTabContent(
    prefs: ReaderPrefsState,
    effectiveTheme: ReaderThemeMode,
    themeColors: ReaderThemeColors,
    enabled: Boolean,
    onSliderFinished: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onThemeChange: (ReaderThemeMode) -> Unit,
    onFollowSystemChange: (Boolean) -> Unit,
    onPageModeChange: (ReaderPageMode) -> Unit,
    onVolumeKeyPagingChange: ((Boolean) -> Unit)?,
) {
    val haptic = rememberHapticCue()
    val isAutoBrightness = prefs.brightness >= 1f
    val manualBrightness = prefs.manualBrightness.coerceIn(ReaderManualBrightnessRange)
    val autoInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.mdPlus, vertical = Spacing.smPlus),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        val brightnessLabel = stringResource(Res.string.reader_settings_brightness)
        ReaderControlCard(themeColors = themeColors) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Filled.Brightness6,
                    contentDescription = null,
                    tint = themeColors.secondary,
                    modifier = Modifier.size(Sizes.s18),
                )
                Slider(
                    value = manualBrightness,
                    onValueChange = { value ->
                        onBrightnessChange(value.coerceIn(ReaderManualBrightnessRange))
                    },
                    onValueChangeFinished = onSliderFinished,
                    valueRange = ReaderManualBrightnessRange,
                    enabled = enabled,
                    colors = readerSliderColors(themeColors),
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp)
                        .semantics { contentDescription = brightnessLabel },
                )
                Text(
                    text = readerBrightnessLabel(prefs.brightness),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = themeColors.secondary,
                )
                Surface(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.TOGGLE)
                        onBrightnessChange(if (isAutoBrightness) manualBrightness else 1f)
                        onSliderFinished()
                    },
                    enabled = enabled,
                    interactionSource = autoInteraction,
                    shape = AppShapes.pill,
                    color = if (isAutoBrightness) themeColors.text else themeColors.text.copy(alpha = 0.08f),
                    modifier = Modifier.pressScale(autoInteraction),
                ) {
                    Text(
                        text = stringResource(Res.string.reader_option_auto),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (isAutoBrightness) themeColors.background else themeColors.text,
                        modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
                    )
                }
            }
        }

        ReaderControlCard(themeColors = themeColors) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.reader_settings_font_size),
                    style = MaterialTheme.typography.labelLarge,
                    color = themeColors.text,
                    modifier = Modifier.weight(1f),
                )
                ReaderFontSizeButtons(
                    fontSize = prefs.fontSize,
                    onFontSizeChange = onFontSizeChange,
                    enabled = enabled,
                    themeColors = themeColors,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
            ReaderPanelSectionLabel(
                text = stringResource(Res.string.reader_settings_section_theme),
                themeColors = themeColors,
            )
            ReaderThemeSwatchesRow(
                selected = effectiveTheme,
                enabled = enabled,
                containerThemeColors = themeColors,
                onSelect = onThemeChange,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.xxs, start = Spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.reader_settings_follow_system),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = themeColors.text,
                    )
                    Text(
                        text = stringResource(Res.string.reader_settings_follow_system_desc),
                        style = MaterialTheme.typography.labelSmall,
                        color = themeColors.secondary,
                    )
                }
                Switch(
                    checked = prefs.followSystem,
                    onCheckedChange = onFollowSystemChange,
                    enabled = enabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = themeColors.background,
                        checkedTrackColor = themeColors.text,
                        uncheckedThumbColor = themeColors.secondary,
                        uncheckedTrackColor = themeColors.text.copy(alpha = 0.08f),
                        uncheckedBorderColor = themeColors.divider,
                    ),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
            ReaderPanelSectionLabel(
                text = stringResource(Res.string.reader_settings_section_page_mode),
                themeColors = themeColors,
            )
            SettingSegmentedRow(
                options = ReaderPageMode.entries.toList(),
                selected = prefs.pageMode,
                enabled = { enabled },
                labelRes = { mode -> READER_PAGE_MODE_NAME_RES[mode.ordinal] },
                onSelect = onPageModeChange,
            )
            if (prefs.pageMode != ReaderPageMode.SCROLL && onVolumeKeyPagingChange != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.xxs, start = Spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.reader_settings_volume_paging),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = themeColors.text,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = prefs.volumeKeyPaging,
                        onCheckedChange = {
                            haptic(PixivHaptics.HapticCue.TOGGLE)
                            onVolumeKeyPagingChange(it)
                        },
                        enabled = enabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = themeColors.background,
                            checkedTrackColor = themeColors.text,
                            uncheckedThumbColor = themeColors.secondary,
                            uncheckedTrackColor = themeColors.text.copy(alpha = 0.08f),
                            uncheckedBorderColor = themeColors.divider,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TypographyTabContent(
    prefs: ReaderPrefsState,
    themeColors: ReaderThemeColors,
    showChineseConvert: Boolean,
    enabled: Boolean,
    onSliderFinished: () -> Unit,
    onFontFamilyChange: (String) -> Unit,
    onFontWeightChange: (Int) -> Unit,
    onParagraphIndentChange: (Int) -> Unit,
    onParagraphSpacingChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onLetterSpacingChange: (Float) -> Unit,
    onDualPageModeChange: (ReaderDualPageMode) -> Unit,
    onChineseConvertChange: (Int) -> Unit,
    onResetTypography: () -> Unit,
    onImportFont: () -> Unit,
    onClearFont: () -> Unit,
) {
    val hasCustomFont = prefs.customFontPath.isNotBlank()
    val selectedWeightPreset = if (prefs.fontWeight in FONT_WEIGHT_PRESETS) prefs.fontWeight else CUSTOM_WEIGHT_TOKEN

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.mdPlus, vertical = Spacing.smPlus),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
            ReaderPanelSectionLabel(
                text = stringResource(Res.string.reader_settings_section_font),
                themeColors = themeColors,
            )
            SettingSegmentedRow(
                options = READER_FONT_FAMILY_KEYS,
                selected = prefs.fontFamily,
                enabled = { enabled },
                labelRes = { key -> READER_FONT_FAMILY_NAME_RES[READER_FONT_FAMILY_KEYS.indexOf(key)] },
                onSelect = onFontFamilyChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedButton(
                    onClick = onImportFont,
                    enabled = enabled,
                    modifier = Modifier.weight(1f).height(36.dp),
                    contentPadding = PaddingValues(horizontal = Spacing.smPlus, vertical = 0.dp),
                    border = BorderStroke(0.5.dp, themeColors.text.copy(alpha = 0.24f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = themeColors.text,
                        disabledContentColor = themeColors.secondary,
                    ),
                ) {
                    Text(
                        text = stringResource(
                            if (hasCustomFont) Res.string.reader_settings_change_custom_font
                            else Res.string.reader_settings_import_custom_font,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasCustomFont) {
                    OutlinedButton(
                        onClick = onClearFont,
                        enabled = enabled,
                        modifier = Modifier.weight(1f).height(36.dp),
                        contentPadding = PaddingValues(horizontal = Spacing.smPlus, vertical = 0.dp),
                        border = BorderStroke(0.5.dp, themeColors.text.copy(alpha = 0.24f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = themeColors.text,
                            disabledContentColor = themeColors.secondary,
                        ),
                    ) {
                        Text(
                            text = stringResource(Res.string.reader_settings_clear),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
            ReaderPanelSectionLabel(
                text = stringResource(Res.string.reader_settings_font_weight),
                themeColors = themeColors,
            )
            SettingSegmentedRow(
                options = FONT_WEIGHT_OPTIONS.map { it.first },
                selected = selectedWeightPreset,
                enabled = { enabled },
                labelRes = { token -> FONT_WEIGHT_OPTIONS.first { it.first == token }.second },
                onSelect = { token ->
                    val targetWeight = if (token == CUSTOM_WEIGHT_TOKEN) {
                        if (prefs.fontWeight in FONT_WEIGHT_PRESETS) 500 else prefs.fontWeight
                    } else {
                        token
                    }
                    onFontWeightChange(targetWeight)
                    onSliderFinished()
                },
            )
            AnimatedVisibility(visible = selectedWeightPreset == CUSTOM_WEIGHT_TOKEN) {
                ReaderSliderCard(
                    onSliderFinished = onSliderFinished,
                    title = stringResource(Res.string.reader_settings_font_weight_custom_desc),
                    valueText = prefs.fontWeight.toString(),
                    value = prefs.fontWeight.toFloat(),
                    valueRange = 100f..900f,
                    onValueChange = { onFontWeightChange(it.roundToInt()) },
                    minLabel = "100",
                    maxLabel = "900",
                    themeColors = themeColors,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
                )
            }
        }

        val lineMultiplier = 1.6f + prefs.lineHeight
        // 旧版允许更宽的范围。打开面板时确定刻度，避免拖动跨过新边界时滑块跳位。
        val wideLineRange = remember { lineMultiplier !in 1.2f..2.2f }
        val wideLetterRange = remember { prefs.letterSpacing !in -0.05f..0.25f }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            ReaderSliderCard(
                onSliderFinished = onSliderFinished,
                title = stringResource(Res.string.reader_settings_line_spacing),
                valueText = fixedDigits(lineMultiplier, 100) + "x",
                value = lineMultiplier,
                valueRange = if (wideLineRange) 0.6f..2.6f else 1.2f..2.2f,
                steps = if (wideLineRange) 39 else 19,
                onValueChange = { onLineHeightChange(roundStep(it - 1.6f, 0.05f)) },
                minLabel = if (wideLineRange) "0.6x" else "1.2x",
                maxLabel = if (wideLineRange) "2.6x" else "2.2x",
                themeColors = themeColors,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            ReaderSliderCard(
                onSliderFinished = onSliderFinished,
                title = stringResource(Res.string.reader_settings_paragraph_spacing),
                valueText = formatEm(prefs.paragraphSpacing),
                value = prefs.paragraphSpacing.coerceIn(0f, 2f),
                valueRange = 0f..2f,
                steps = 19,
                onValueChange = { onParagraphSpacingChange(roundStep(it, 0.1f)) },
                minLabel = "0",
                maxLabel = "2em",
                themeColors = themeColors,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            ReaderSliderCard(
                onSliderFinished = onSliderFinished,
                title = stringResource(Res.string.reader_settings_indent),
                valueText = stringResource(Res.string.reader_settings_indent_value, prefs.paragraphIndent),
                value = prefs.paragraphIndent.toFloat().coerceIn(0f, 4f),
                valueRange = 0f..4f,
                steps = 3,
                onValueChange = { onParagraphIndentChange(it.roundToInt()) },
                minLabel = "0",
                maxLabel = "4",
                themeColors = themeColors,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            ReaderSliderCard(
                onSliderFinished = onSliderFinished,
                title = stringResource(Res.string.reader_settings_letter_spacing),
                valueText = formatEm(prefs.letterSpacing),
                value = prefs.letterSpacing,
                valueRange = if (wideLetterRange) -0.5f..0.5f else -0.05f..0.25f,
                steps = if (wideLetterRange) 39 else 11,
                onValueChange = { onLetterSpacingChange(roundStep(it, 0.025f)) },
                minLabel = if (wideLetterRange) "-0.5" else "-0.05",
                maxLabel = if (wideLetterRange) "+0.5em" else "+0.25em",
                themeColors = themeColors,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
            ReaderPanelSectionLabel(
                text = stringResource(Res.string.reader_settings_dual_page),
                themeColors = themeColors,
            )
            SettingSegmentedRow(
                options = ReaderDualPageMode.entries.toList(),
                selected = prefs.dualPageMode,
                enabled = { enabled },
                labelRes = { mode -> READER_DUAL_PAGE_NAME_RES[mode.ordinal] },
                onSelect = onDualPageModeChange,
            )
        }

        if (showChineseConvert) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
                ReaderPanelSectionLabel(
                    text = stringResource(Res.string.reader_settings_chinese_convert),
                    themeColors = themeColors,
                )
                SettingSegmentedRow(
                    options = CHINESE_CONVERT_OPTIONS.map { it.first },
                    selected = prefs.chineseConvert,
                    enabled = { enabled },
                    labelRes = { value -> CHINESE_CONVERT_OPTIONS.first { it.first == value }.second },
                    onSelect = onChineseConvertChange,
                )
            }
        }

        val haptic = rememberHapticCue()
        val resetInteraction = remember { MutableInteractionSource() }
        TextButton(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onResetTypography()
            },
            enabled = enabled,
            interactionSource = resetInteraction,
            shape = AppShapes.pill,
            colors = ButtonDefaults.textButtonColors(contentColor = themeColors.secondary),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .pressScale(resetInteraction),
        ) {
            Text(
                text = stringResource(Res.string.reader_settings_reset_typography),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** 四套独立阅读主题实色预览卡：直接展示对应纸面底色与文字色，点击即时切换。 */
@Composable
private fun ReaderThemeSwatchesRow(
    selected: ReaderThemeMode,
    enabled: Boolean,
    containerThemeColors: ReaderThemeColors,
    onSelect: (ReaderThemeMode) -> Unit,
) {
    val haptic = rememberHapticCue()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
    ) {
        ReaderThemeMode.entries.forEach { mode ->
            val swatch = remember(mode) { readerThemeColors(mode) }
            val isSelected = mode == selected
            val borderColor = if (isSelected) {
                containerThemeColors.text
            } else {
                containerThemeColors.text.copy(alpha = 0.16f)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(AppShapes.card)
                    .background(swatch.background)
                    .border(if (isSelected) 1.5.dp else 0.5.dp, borderColor, AppShapes.card)
                    .semantics { this.selected = isSelected }
                    .clickable(enabled = enabled, role = Role.RadioButton) {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onSelect(mode)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = swatch.text,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = stringResource(READER_THEME_NAME_RES[mode.ordinal]),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = swatch.text,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** 将阅读器独立配色注入局部 MaterialTheme，确保状态页、分段滑块与文本均不引入应用主题色。 */
@Composable
fun ReaderScopedTheme(
    themeColors: ReaderThemeColors,
    content: @Composable () -> Unit,
) {
    val trackBg = themeColors.text.copy(alpha = 0.08f)
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = themeColors.text,
            onPrimary = themeColors.background,
            primaryContainer = trackBg,
            onPrimaryContainer = themeColors.text,
            onSurface = themeColors.text,
            onSurfaceVariant = themeColors.secondary,
            surface = themeColors.background,
            surfaceContainer = trackBg,
            surfaceContainerLow = trackBg,
            surfaceContainerHigh = trackBg,
            surfaceContainerHighest = themeColors.background,
            outlineVariant = themeColors.divider,
        ),
        content = content,
    )
}

@Composable
private fun ReaderPanelSectionLabel(
    text: String,
    themeColors: ReaderThemeColors,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = themeColors.secondary,
        modifier = Modifier.padding(start = Spacing.xxs),
    )
}

@Composable
private fun ReaderControlCard(
    themeColors: ReaderThemeColors,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.card)
            .background(themeColors.text.copy(alpha = 0.05f))
            .padding(horizontal = Spacing.smPlus, vertical = Spacing.xsPlus),
        content = content,
    )
}

@Composable
private fun ReaderSliderCard(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onSliderFinished: () -> Unit,
    minLabel: String,
    maxLabel: String,
    themeColors: ReaderThemeColors,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    steps: Int = 0,
) {
    ReaderControlCard(themeColors = themeColors, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = themeColors.secondary,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = themeColors.text,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onSliderFinished,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            colors = readerSliderColors(themeColors),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .padding(horizontal = Spacing.xxs),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = minLabel,
                style = MaterialTheme.typography.labelSmall,
                color = themeColors.secondary,
            )
            Text(
                text = maxLabel,
                style = MaterialTheme.typography.labelSmall,
                color = themeColors.secondary,
            )
        }
    }
}

@Composable
private fun readerSliderColors(themeColors: ReaderThemeColors) = SliderDefaults.colors(
    thumbColor = themeColors.text,
    activeTrackColor = themeColors.text.copy(alpha = 0.72f),
    inactiveTrackColor = themeColors.divider,
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent,
    disabledThumbColor = themeColors.secondary,
    disabledActiveTrackColor = themeColors.secondary,
    disabledInactiveTrackColor = themeColors.divider,
)

@Composable
private fun ReaderFontSizeButtons(
    fontSize: Float,
    onFontSizeChange: (Float) -> Unit,
    enabled: Boolean,
    themeColors: ReaderThemeColors,
) {
    val haptic = rememberHapticCue()
    val smallerInteraction = remember { MutableInteractionSource() }
    val largerInteraction = remember { MutableInteractionSource() }
    val colors = IconButtonDefaults.outlinedIconButtonColors(
        contentColor = themeColors.text,
        disabledContentColor = themeColors.text.copy(alpha = 0.35f),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedIconButton(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onFontSizeChange(stepReaderFontSize(fontSize, -1))
            },
            enabled = enabled && fontSize > ReaderFontSizeRange.start,
            interactionSource = smallerInteraction,
            modifier = Modifier
                .size(40.dp)
                .pressScale(smallerInteraction),
            colors = colors,
            border = BorderStroke(0.5.dp, themeColors.text.copy(alpha = 0.28f)),
        ) {
            Icon(
                imageVector = Icons.Default.Remove,
                contentDescription = stringResource(Res.string.reader_settings_font_smaller),
                modifier = Modifier.size(Sizes.s18),
            )
        }
        Text(
            text = "${fontSize.roundToInt()}sp",
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = themeColors.text,
            modifier = Modifier.padding(horizontal = Spacing.md),
        )
        OutlinedIconButton(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onFontSizeChange(stepReaderFontSize(fontSize, 1))
            },
            enabled = enabled && fontSize < ReaderFontSizeRange.endInclusive,
            interactionSource = largerInteraction,
            modifier = Modifier
                .size(40.dp)
                .pressScale(largerInteraction),
            colors = colors,
            border = BorderStroke(0.5.dp, themeColors.text.copy(alpha = 0.28f)),
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(Res.string.reader_settings_font_larger),
                modifier = Modifier.size(Sizes.s18),
            )
        }
    }
}

@Composable
private fun readerBrightnessLabel(value: Float): String =
    if (value >= 1f) {
        stringResource(Res.string.reader_option_auto)
    } else {
        "${((value / READER_BRIGHTNESS_MAX_MANUAL) * 100f).roundToInt().coerceIn(5, 100)}%"
    }

@Composable
private fun <T> SettingSegmentedRow(
    options: List<T>,
    selected: T,
    enabled: (T) -> Boolean = { true },
    labelRes: (T) -> UiStringId,
    onSelect: (T) -> Unit,
) {
    PillSegmentedRow(
        options = options.map { it to labelRes(it) },
        selected = selected,
        onSelect = onSelect,
        optionEnabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

private val FONT_WEIGHT_PRESETS = intArrayOf(300, 400, 700)
private const val CUSTOM_WEIGHT_TOKEN = -1

private val FONT_WEIGHT_OPTIONS = listOf(
    300 to Res.string.reader_settings_font_weight_thin,
    400 to Res.string.reader_settings_font_weight_normal,
    700 to Res.string.reader_settings_font_weight_bold,
    CUSTOM_WEIGHT_TOKEN to Res.string.reader_option_custom,
)

private fun roundStep(value: Float, step: Float): Float =
    (value / step).roundToInt() * step

private fun fixedDigits(value: Float, precision: Int): String {
    val scaled = (value * precision).roundToInt()
    val fraction = (scaled % precision).toString().padStart(precision.toString().length - 1, '0')
    return "${scaled / precision}.$fraction"
}

private fun formatEm(value: Float): String {
    if (value == 0f) return "0"
    val sign = if (value > 0f) "+" else "-"
    return sign + fixedDigits(kotlin.math.abs(value), 1000).removeSuffix("0")
}

private val CHINESE_CONVERT_OPTIONS = listOf(
    0 to Res.string.reader_option_off,
    1 to Res.string.reader_settings_convert_s2t,
    2 to Res.string.reader_settings_convert_t2s,
)
