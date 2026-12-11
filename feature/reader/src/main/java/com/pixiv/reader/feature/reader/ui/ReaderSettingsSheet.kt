package com.pixiv.reader.feature.reader.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.state.ReaderPrefsState
import com.pixiv.reader.feature.reader.state.ReaderFontSizeRange
import com.pixiv.reader.feature.reader.state.stepReaderFontSize
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    prefs: ReaderPrefsState,
    effectiveTheme: ReaderThemeMode,
    showChineseConvert: Boolean,
    onChineseConvertChange: (Int) -> Unit,
    onFontSizeChange: (Float) -> Unit,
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
    onImportFont: () -> Unit,
    onClearFont: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hasCustomFont = prefs.customFontPath.isNotBlank()
    var advancedExpanded by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lgPlus)
                .padding(bottom = 28.dp),
        ) {
            Text(
                stringResource(R.string.reader_settings_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            SettingsSectionTitle(R.string.reader_settings_section_typography, Icons.Filled.FormatSize, SettingAccentAmber)
            TypographyCard(
                title = stringResource(R.string.reader_settings_font_size),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                ) {
                    ReaderFontSizeButtons(prefs.fontSize, onFontSizeChange)
                }
            }

            SliderCard(
                title = stringResource(R.string.reader_settings_brightness),
                valueText = readerBrightnessLabel(prefs.brightness),
                value = prefs.brightness,
                valueRange = ReaderBrightnessRange,
                onValueChange = onBrightnessChange,
                minLabel = "5%",
                maxLabel = stringResource(R.string.reader_settings_brightness_auto),
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.smPlus),
            )

            SettingsSectionTitle(R.string.reader_settings_section_theme, Icons.Filled.Palette, SettingAccentViolet)
            SettingSegmentedRow(
                options = ReaderThemeMode.entries.toList(),
                selected = effectiveTheme,
                enabled = { !prefs.followSystem },
                labelRes = { mode -> READER_THEME_NAME_RES[ReaderThemeMode.entries.indexOf(mode)] },
                onSelect = onThemeChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.smPlus),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.reader_settings_follow_system), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.reader_settings_follow_system_desc),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = prefs.followSystem, onCheckedChange = onFollowSystemChange)
            }

            SettingsSectionTitle(R.string.reader_settings_section_page_mode, Icons.Filled.SwapVert, SettingAccentTeal)
            SettingSegmentedRow(
                options = ReaderPageMode.entries.toList(),
                selected = prefs.pageMode,
                labelRes = { mode -> READER_PAGE_MODE_NAME_RES[ReaderPageMode.entries.indexOf(mode)] },
                onSelect = onPageModeChange,
            )

            // 渐进式披露：字重、缩进、间距、字体与双页等进阶参数按需展开，避免首屏 14 项平铺造成视觉压迫
            TextButton(
                onClick = { advancedExpanded = !advancedExpanded },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.md),
            ) {
                Text(
                    text = stringResource(
                        if (advancedExpanded) R.string.reader_settings_advanced_collapse
                        else R.string.reader_settings_advanced_expand,
                    ),
                )
                Icon(
                    imageVector = if (advancedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.padding(start = Spacing.xs).size(Sizes.s18),
                )
            }

            AnimatedVisibility(visible = advancedExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FontWeightCard(
                        fontWeight = prefs.fontWeight,
                        onFontWeightChange = onFontWeightChange,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AnimatedVisibility(visible = prefs.fontWeight !in FONT_WEIGHT_PRESETS) {
                        SliderCard(
                            title = stringResource(R.string.reader_settings_font_weight_custom_desc),
                            valueText = prefs.fontWeight.toString(),
                            value = prefs.fontWeight.toFloat(),
                            valueRange = 100f..900f,
                            onValueChange = { onFontWeightChange(it.roundToInt()) },
                            minLabel = "100",
                            maxLabel = "900",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus)) {
                        SliderCard(
                            title = stringResource(R.string.reader_settings_indent),
                            valueText = stringResource(R.string.reader_settings_indent_value, prefs.paragraphIndent),
                            value = prefs.paragraphIndent.toFloat(),
                            valueRange = 0f..4f,
                            steps = 3,
                            onValueChange = { onParagraphIndentChange(it.roundToInt()) },
                            minLabel = "0",
                            maxLabel = "4",
                            modifier = Modifier.weight(1f),
                        )
                        SliderCard(
                            title = stringResource(R.string.reader_settings_paragraph_spacing),
                            valueText = formatEm(prefs.paragraphSpacing),
                            value = prefs.paragraphSpacing,
                            valueRange = 0f..2f,
                            steps = 19,
                            onValueChange = { onParagraphSpacingChange(roundStep(it, 0.1f)) },
                            minLabel = "0",
                            maxLabel = "2em",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus)) {
                        SliderCard(
                            title = stringResource(R.string.reader_settings_line_spacing),
                            valueText = String.format(Locale.US, "%.2f", prefs.lineHeight),
                            value = prefs.lineHeight,
                            valueRange = -1f..1f,
                            steps = 39,
                            onValueChange = { onLineHeightChange(roundStep(it, 0.05f)) },
                            minLabel = "-1.0",
                            maxLabel = "+1.0",
                            modifier = Modifier.weight(1f),
                        )
                        SliderCard(
                            title = stringResource(R.string.reader_settings_letter_spacing),
                            valueText = formatEm(prefs.letterSpacing),
                            value = prefs.letterSpacing,
                            valueRange = -0.5f..0.5f,
                            steps = 19,
                            onValueChange = { onLetterSpacingChange(roundStep(it, 0.05f)) },
                            minLabel = "-0.5",
                            maxLabel = "0.5em",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    SettingsSectionTitle(R.string.reader_settings_section_font, Icons.Filled.FontDownload, SettingAccentBlue)
                    SettingSegmentedRow(
                        options = READER_FONT_FAMILY_KEYS,
                        selected = prefs.fontFamily,
                        labelRes = { key -> READER_FONT_FAMILY_NAME_RES[READER_FONT_FAMILY_KEYS.indexOf(key)] },
                        onSelect = onFontFamilyChange,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                    ) {
                        OutlinedButton(onClick = onImportFont, modifier = Modifier.weight(1f)) {
                            Text(if (hasCustomFont) stringResource(R.string.reader_settings_change_custom_font) else stringResource(R.string.reader_settings_import_custom_font))
                        }
                        if (hasCustomFont) {
                            OutlinedButton(onClick = onClearFont, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.reader_settings_clear))
                            }
                        }
                    }

                    SettingsSectionTitle(R.string.reader_settings_dual_page, Icons.AutoMirrored.Filled.MenuBook, SettingAccentGreen)
                    SettingSegmentedRow(
                        options = ReaderDualPageMode.entries.toList(),
                        selected = prefs.dualPageMode,
                        labelRes = { mode -> READER_DUAL_PAGE_NAME_RES[ReaderDualPageMode.entries.indexOf(mode)] },
                        onSelect = onDualPageModeChange,
                    )

                    if (showChineseConvert) {
                        SettingsSectionTitle(R.string.reader_settings_chinese_convert, Icons.Filled.Translate, SettingAccentPink)
                        SettingSegmentedRow(
                            options = CHINESE_CONVERT_OPTIONS.map { it.first },
                            selected = prefs.chineseConvert,
                            labelRes = { value -> CHINESE_CONVERT_OPTIONS.first { it.first == value }.second },
                            onSelect = onChineseConvertChange,
                        )
                    }
                }
            }
        }
    }
}

private val ReaderBrightnessRange = 0.05f..1f

@Composable
internal fun ReaderQuickAppearance(
    prefs: ReaderPrefsState,
    effectiveTheme: ReaderThemeMode,
    themeColors: ReaderThemeColors,
    enabled: Boolean,
    onFontSizeChange: (Float) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onThemeChange: (ReaderThemeMode) -> Unit,
    onMoreSettings: () -> Unit,
) {
    ReaderPanelSurface(themeColors) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.md, vertical = Spacing.xs),
        ) {
            val brightnessLabel = stringResource(R.string.reader_settings_brightness)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(brightnessLabel, style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = prefs.brightness,
                    onValueChange = onBrightnessChange,
                    valueRange = ReaderBrightnessRange,
                    enabled = enabled,
                    colors = SliderDefaults.colors(
                        thumbColor = themeColors.text,
                        activeTrackColor = themeColors.secondary,
                        inactiveTrackColor = themeColors.divider,
                        disabledThumbColor = themeColors.text,
                        disabledActiveTrackColor = themeColors.secondary,
                        disabledInactiveTrackColor = themeColors.divider,
                    ),
                    modifier = Modifier.weight(1f).padding(horizontal = Spacing.md)
                        .semantics { contentDescription = brightnessLabel },
                )
                Text(readerBrightnessLabel(prefs.brightness), style = MaterialTheme.typography.labelMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.reader_settings_font_size),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                ReaderFontSizeButtons(prefs.fontSize, onFontSizeChange, enabled, themeColors.text)
            }
            MaterialTheme(
                colorScheme = MaterialTheme.colorScheme.copy(
                    primary = themeColors.text,
                    onSurface = themeColors.text,
                    onSurfaceVariant = themeColors.secondary,
                    surface = themeColors.background,
                    surfaceContainerLow = themeColors.divider,
                    surfaceContainerHigh = themeColors.divider,
                    surfaceContainerHighest = themeColors.background,
                ),
            ) {
                SettingSegmentedRow(
                    options = ReaderThemeMode.entries,
                    selected = effectiveTheme,
                    enabled = { enabled },
                    labelRes = { mode -> READER_THEME_NAME_RES[mode.ordinal] },
                    onSelect = onThemeChange,
                )
            }
            TextButton(
                onClick = onMoreSettings,
                enabled = enabled,
                modifier = Modifier.align(Alignment.End),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = themeColors.text,
                    disabledContentColor = themeColors.secondary,
                ),
            ) {
                Text(stringResource(R.string.reader_settings_more_typography))
            }
        }
    }
}

@Composable
private fun ReaderFontSizeButtons(
    fontSize: Float,
    onFontSizeChange: (Float) -> Unit,
    enabled: Boolean = true,
    color: Color = LocalContentColor.current,
) {
    val colors = IconButtonDefaults.outlinedIconButtonColors(
        contentColor = color,
        disabledContentColor = color.copy(alpha = 0.38f),
    )
    OutlinedIconButton(
        onClick = { onFontSizeChange(stepReaderFontSize(fontSize, -1)) },
        enabled = enabled && fontSize > ReaderFontSizeRange.start,
        colors = colors,
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.30f)),
    ) {
        Icon(Icons.Default.Remove, stringResource(R.string.reader_settings_font_smaller), Modifier.size(Sizes.s16))
    }
    Text(
        "${fontSize.roundToInt()}sp",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = Spacing.sm),
    )
    OutlinedIconButton(
        onClick = { onFontSizeChange(stepReaderFontSize(fontSize, 1)) },
        enabled = enabled && fontSize < ReaderFontSizeRange.endInclusive,
        colors = colors,
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.30f)),
    ) {
        Icon(Icons.Default.Add, stringResource(R.string.reader_settings_font_larger), Modifier.size(Sizes.s16))
    }
}

@Composable
private fun readerBrightnessLabel(value: Float): String =
    if (value >= ReaderBrightnessRange.endInclusive) {
        stringResource(R.string.reader_settings_brightness_auto)
    } else {
        "${(value * 100).roundToInt()}%"
    }

@Composable
private fun SettingsSectionTitle(@StringRes titleRes: Int, icon: ImageVector, accent: Color) {
    SectionTitle(
        text = stringResource(titleRes),
        modifier = Modifier.padding(top = 18.dp),
        icon = icon,
        accent = accent,
        style = MaterialTheme.typography.labelLarge,
    )
}

private val FONT_WEIGHT_PRESETS = intArrayOf(300, 400, 700)

private val FONT_WEIGHT_MENU_ITEMS = listOf(
    300 to R.string.reader_settings_font_weight_thin,
    400 to R.string.reader_settings_font_weight_normal,
    700 to R.string.reader_settings_font_weight_bold,
    500 to R.string.reader_settings_font_weight_custom,
)

@Composable
private fun FontWeightCard(
    fontWeight: Int,
    onFontWeightChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val label = when (fontWeight) {
        300 -> stringResource(R.string.reader_settings_font_weight_thin)
        400 -> stringResource(R.string.reader_settings_font_weight_normal)
        700 -> stringResource(R.string.reader_settings_font_weight_bold)
        else -> stringResource(R.string.reader_settings_font_weight_custom)
    }
    TypographyCard(
        title = stringResource(R.string.reader_settings_font_weight),
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxWidth().padding(top = Spacing.xxs)) {
            OutlinedButton(
                onClick = { menuOpen = true },
                modifier = Modifier.fillMaxWidth().height(30.dp),
                contentPadding = PaddingValues(horizontal = Spacing.smPlus),
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.s18),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = AppShapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                FONT_WEIGHT_MENU_ITEMS.forEach { (weight, labelRes) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(labelRes)) },
                        onClick = { onFontWeightChange(weight); menuOpen = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun TypographyCard(
    title: String,
    modifier: Modifier = Modifier,
    valueText: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(AppShapes.card)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = Spacing.smPlus, vertical = Spacing.xsPlus),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (valueText != null) {
                Text(
                    valueText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        content()
    }
}

@Composable
private fun SliderCard(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    minLabel: String,
    maxLabel: String,
    modifier: Modifier = Modifier,
    steps: Int = 0,
) {
    TypographyCard(
        title = title,
        valueText = valueText,
        modifier = modifier,
    ) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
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
                minLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                maxLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun roundStep(value: Float, step: Float): Float =
    Math.round(value / step) * step

@Composable
private fun <T> SettingSegmentedRow(
    options: List<T>,
    selected: T,
    enabled: (T) -> Boolean = { true },
    labelRes: (T) -> Int,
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

private fun formatEm(value: Float): String {
    val rounded = Math.round(value * 100) / 100f
    return if (rounded == 0f) "0"
    else if (rounded > 0) "+${String.format(Locale.US, "%.2f", rounded)}"
    else String.format(Locale.US, "%.2f", rounded)
}

private val CHINESE_CONVERT_OPTIONS = listOf(
    0 to R.string.reader_settings_convert_off,
    1 to R.string.reader_settings_convert_s2t,
    2 to R.string.reader_settings_convert_t2s,
)
