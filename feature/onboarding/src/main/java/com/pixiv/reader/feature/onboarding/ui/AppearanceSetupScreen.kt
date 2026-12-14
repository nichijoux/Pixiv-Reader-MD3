package com.pixiv.reader.feature.onboarding.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Dock
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.onboarding.R

enum class AppearanceSetupMode {
    STARTUP,
    SETTINGS,
}

data class AppearanceSetupDraft(
    val themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val dynamicColor: Boolean = true,
    val colorStyleEnabled: Boolean = false,
    val bottomNavBarStyle: BottomNavBarStyle = BottomNavBarStyle.DOCKED,
    val illustCompactCard: Boolean = false,
) {
    fun hasChangesComparedTo(initial: AppearanceSetupDraft): Boolean = this != initial
}

private val AppearanceSetupDraftSaver = listSaver<AppearanceSetupDraft, Any>(
    save = {
        listOf(
            it.themeMode.value,
            it.dynamicColor,
            it.colorStyleEnabled,
            it.bottomNavBarStyle.value,
            it.illustCompactCard,
        )
    },
    restore = { list ->
        AppearanceSetupDraft(
            themeMode = ThemeMode.from(list[0] as Int),
            dynamicColor = list[1] as Boolean,
            colorStyleEnabled = list[2] as Boolean,
            bottomNavBarStyle = BottomNavBarStyle.from(list[3] as Int),
            illustCompactCard = list[4] as Boolean,
        )
    },
)

/**
 * 使用前与设置页共用的 UI 风格可视化对比自定义向导：
 * - 草稿仅作用于本页局部 [PixivReaderTheme] / [LocalColorStyleEnabled]，实时预览、零副作用；
 * - 点击应用/保存时一次性提交，跳过或返回完全保留原始偏好。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSetupScreen(
    mode: AppearanceSetupMode,
    initialDraft: AppearanceSetupDraft,
    onApply: (AppearanceSetupDraft) -> Unit,
    modifier: Modifier = Modifier,
    saving: Boolean = false,
    errorMessage: String? = null,
    onSkip: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    var draft by rememberSaveable(stateSaver = AppearanceSetupDraftSaver) {
        mutableStateOf(initialDraft)
    }
    val systemDark = isSystemInDarkTheme()
    val draftIsDark = when (draft.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        else -> systemDark
    }
    val showBottomBarOption = !currentWindowSizeClass().useRail()
    val showDynamicColorOption = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val haptic = rememberHapticCue()

    if (mode == AppearanceSetupMode.STARTUP) {
        BackHandler(enabled = !saving) { onSkip() }
    }

    PixivReaderTheme(
        darkTheme = draftIsDark,
        dynamicColor = draft.dynamicColor,
    ) {
        CompositionLocalProvider(LocalColorStyleEnabled provides draft.colorStyleEnabled) {
            Scaffold(
                modifier = modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    if (mode == AppearanceSetupMode.SETTINGS) {
                        TopAppBar(
                            title = { Text(stringResource(R.string.appearance_setup_settings_title)) },
                            navigationIcon = {
                                IconButton(onClick = onBack, enabled = !saving) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(CoreUiR.string.core_cd_back),
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                            ),
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                modifier = Modifier
                                    .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        onSkip()
                                    },
                                    enabled = !saving,
                                ) {
                                    Text(
                                        text = stringResource(R.string.onboarding_skip),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    if (!errorMessage.isNullOrBlank()) {
                                        Text(
                                            text = errorMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            haptic(PixivHaptics.HapticCue.SUCCESS)
                                            onApply(draft)
                                        },
                                        enabled = !saving,
                                        shape = AppShapes.pill,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp),
                                    ) {
                                        if (saving) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(Sizes.s18),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                            )
                                            Spacer(Modifier.width(Spacing.sm))
                                        }
                                        Text(
                                            text = stringResource(
                                                if (mode == AppearanceSetupMode.STARTUP) {
                                                    R.string.appearance_setup_apply_continue
                                                } else {
                                                    R.string.appearance_setup_save_changes
                                                },
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            ) { padding ->
                AdaptiveContentBox(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            horizontal = Spacing.lg,
                            vertical = Spacing.md,
                        ),
                        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                    ) {
                        item(key = "header") {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                if (mode == AppearanceSetupMode.STARTUP) {
                                    AccentIconBadge(
                                        icon = Icons.Filled.Style,
                                        accent = SettingAccentViolet,
                                        size = Sizes.s48,
                                        cornerRadius = 14.dp,
                                        iconSize = Sizes.s24,
                                    )
                                    Text(
                                        text = stringResource(R.string.appearance_setup_title),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.appearance_setup_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // ① 主题模式：左浅色 / 右深色 + 下方跟随系统
                        item(key = "theme_mode") {
                            Column(
                                modifier = Modifier.selectableGroup(),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                SectionTitle(
                                    text = stringResource(R.string.appearance_setup_theme_title),
                                    icon = Icons.Filled.Palette,
                                    accent = SettingAccentViolet,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                ) {
                                    StyleComparisonCard(
                                        title = stringResource(R.string.appearance_setup_theme_light),
                                        subtitle = stringResource(R.string.appearance_setup_theme_light_desc),
                                        selected = draft.themeMode == ThemeMode.LIGHT,
                                        onSelect = { draft = draft.copy(themeMode = ThemeMode.LIGHT) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        PixivReaderTheme(darkTheme = false, dynamicColor = draft.dynamicColor) {
                                            MiniAppThemePreview()
                                        }
                                    }
                                    StyleComparisonCard(
                                        title = stringResource(R.string.appearance_setup_theme_dark),
                                        subtitle = stringResource(R.string.appearance_setup_theme_dark_desc),
                                        selected = draft.themeMode == ThemeMode.DARK,
                                        onSelect = { draft = draft.copy(themeMode = ThemeMode.DARK) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        PixivReaderTheme(darkTheme = true, dynamicColor = draft.dynamicColor) {
                                            MiniAppThemePreview()
                                        }
                                    }
                                }
                                FollowSystemOptionRow(
                                    selected = draft.themeMode == ThemeMode.FOLLOW_SYSTEM,
                                    onSelect = { draft = draft.copy(themeMode = ThemeMode.FOLLOW_SYSTEM) },
                                )
                            }
                        }

                        // ② 动态取色（Android 12+）
                        if (showDynamicColorOption) {
                            item(key = "dynamic_color") {
                                Column(
                                    modifier = Modifier.selectableGroup(),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    SectionTitle(
                                        text = stringResource(R.string.appearance_setup_dynamic_title),
                                        icon = Icons.Filled.AutoAwesome,
                                        accent = SettingAccentPink,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                    ) {
                                        StyleComparisonCard(
                                            title = stringResource(R.string.appearance_setup_dynamic_off),
                                            subtitle = stringResource(R.string.appearance_setup_dynamic_off_desc),
                                            selected = !draft.dynamicColor,
                                            onSelect = { draft = draft.copy(dynamicColor = false) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            PixivReaderTheme(darkTheme = draftIsDark, dynamicColor = false) {
                                                MiniPalettePreview()
                                            }
                                        }
                                        StyleComparisonCard(
                                            title = stringResource(R.string.appearance_setup_dynamic_on),
                                            subtitle = stringResource(R.string.appearance_setup_dynamic_on_desc),
                                            selected = draft.dynamicColor,
                                            onSelect = { draft = draft.copy(dynamicColor = true) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            PixivReaderTheme(darkTheme = draftIsDark, dynamicColor = true) {
                                                MiniPalettePreview()
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // ③ 色彩风格：经典单色 vs 彩色点缀
                        item(key = "color_style") {
                            Column(
                                modifier = Modifier.selectableGroup(),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                SectionTitle(
                                    text = stringResource(R.string.appearance_setup_color_style_title),
                                    icon = Icons.Filled.ColorLens,
                                    accent = SettingAccentBlue,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                ) {
                                    StyleComparisonCard(
                                        title = stringResource(R.string.appearance_setup_color_mono),
                                        subtitle = stringResource(R.string.appearance_setup_color_mono_desc),
                                        selected = !draft.colorStyleEnabled,
                                        onSelect = { draft = draft.copy(colorStyleEnabled = false) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        CompositionLocalProvider(LocalColorStyleEnabled provides false) {
                                            MiniColorStylePreview()
                                        }
                                    }
                                    StyleComparisonCard(
                                        title = stringResource(R.string.appearance_setup_color_accent),
                                        subtitle = stringResource(R.string.appearance_setup_color_accent_desc),
                                        selected = draft.colorStyleEnabled,
                                        onSelect = { draft = draft.copy(colorStyleEnabled = true) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        CompositionLocalProvider(LocalColorStyleEnabled provides true) {
                                            MiniColorStylePreview()
                                        }
                                    }
                                }
                            }
                        }

                        // ④ 底栏样式（手机/窄屏展示）：贴边栏 vs 悬浮胶囊
                        if (showBottomBarOption) {
                            item(key = "bottom_bar") {
                                Column(
                                    modifier = Modifier.selectableGroup(),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    SectionTitle(
                                        text = stringResource(R.string.appearance_setup_nav_bar_title),
                                        icon = Icons.Filled.Dock,
                                        accent = SettingAccentOrange,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                    ) {
                                        StyleComparisonCard(
                                            title = stringResource(R.string.appearance_setup_nav_docked),
                                            subtitle = stringResource(R.string.appearance_setup_nav_docked_desc),
                                            selected = draft.bottomNavBarStyle == BottomNavBarStyle.DOCKED,
                                            onSelect = { draft = draft.copy(bottomNavBarStyle = BottomNavBarStyle.DOCKED) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            MiniBottomNavPreview(floating = false)
                                        }
                                        StyleComparisonCard(
                                            title = stringResource(R.string.appearance_setup_nav_floating),
                                            subtitle = stringResource(R.string.appearance_setup_nav_floating_desc),
                                            selected = draft.bottomNavBarStyle == BottomNavBarStyle.FLOATING_CAPSULE,
                                            onSelect = { draft = draft.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            MiniBottomNavPreview(floating = true)
                                        }
                                    }
                                }
                            }
                        }

                        // ⑤ 作品卡片样式：完整信息 vs 纯图紧凑
                        item(key = "card_style") {
                            Column(
                                modifier = Modifier.selectableGroup(),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                SectionTitle(
                                    text = stringResource(R.string.appearance_setup_card_title),
                                    icon = Icons.Filled.PhotoSizeSelectLarge,
                                    accent = SettingAccentTeal,
                                )
                                Text(
                                    text = stringResource(R.string.appearance_setup_card_pinch_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = Spacing.xs),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                ) {
                                    StyleComparisonCard(
                                        title = stringResource(R.string.appearance_setup_card_full),
                                        subtitle = stringResource(R.string.appearance_setup_card_full_desc),
                                        selected = !draft.illustCompactCard,
                                        onSelect = { draft = draft.copy(illustCompactCard = false) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        MiniIllustCardsPreview(compact = false)
                                    }
                                    StyleComparisonCard(
                                        title = stringResource(R.string.appearance_setup_card_compact),
                                        subtitle = stringResource(R.string.appearance_setup_card_compact_desc),
                                        selected = draft.illustCompactCard,
                                        onSelect = { draft = draft.copy(illustCompactCard = true) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        MiniIllustCardsPreview(compact = true)
                                    }
                                }
                            }
                        }

                        item(key = "bottom_spacer") {
                            Spacer(Modifier.height(Spacing.sm))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleComparisonCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    Column(
        modifier = modifier
            .pressScale(interaction)
            .clip(AppShapes.large)
            .border(width = if (selected) 2.dp else 1.dp, color = borderColor, shape = AppShapes.large)
            .background(containerColor)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onSelect()
                },
            )
            .padding(Spacing.smPlus),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(118.dp)
                .clip(AppShapes.card)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    shape = AppShapes.card,
                ),
        ) {
            preview()
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FollowSystemOptionRow(
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clip(AppShapes.cardLarge)
            .border(width = if (selected) 2.dp else 1.dp, color = borderColor, shape = AppShapes.cardLarge)
            .background(containerColor)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onSelect()
                },
            )
            .padding(horizontal = Spacing.md, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        AccentIconBadge(
            icon = Icons.Filled.BrightnessAuto,
            accent = SettingAccentViolet,
            size = Sizes.s32,
            cornerRadius = 10.dp,
            iconSize = Sizes.s18,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.appearance_setup_theme_system),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.appearance_setup_theme_system_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** 主题模式预览：微缩首页骨架（搜索条 + 双列画作卡 + 导航底条）。 */
@Composable
private fun MiniAppThemePreview() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(AppShapes.pill)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MockArtworkCanvas(
                variant = 0,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(AppShapes.small),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MockArtworkCanvas(
                    variant = 1,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(AppShapes.small),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(5.dp)
                        .clip(AppShapes.pill)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(AppShapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(7.dp)
                    .clip(AppShapes.pill)
                    .background(MaterialTheme.colorScheme.primary),
            )
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
            }
        }
    }
}

/** 动态取色预览：直观对比默认蓝与系统壁纸色板的按钮、容器与标签。 */
@Composable
private fun MiniPalettePreview() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(AppShapes.small)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(AppShapes.small)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(AppShapes.small)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(18.dp)
                    .clip(AppShapes.pill)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(18.dp)
                    .clip(AppShapes.pill)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(AppShapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(6.dp)
                    .clip(AppShapes.pill)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)),
            )
        }
    }
}

/** 色彩风格预览：复用真实 AccentIconBadge 对比单色与七色点缀。 */
@Composable
private fun MiniColorStylePreview() {
    val rows: List<Triple<ImageVector, Color, Float>> = listOf(
        Triple(Icons.Filled.Favorite, SettingAccentPink, 0.72f),
        Triple(Icons.Filled.History, SettingAccentBlue, 0.56f),
        Triple(Icons.Filled.Download, SettingAccentTeal, 0.64f),
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        rows.forEach { (icon, accent, lineFraction) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                AccentIconBadge(
                    icon = icon,
                    accent = accent,
                    size = 24.dp,
                    cornerRadius = 7.dp,
                    iconSize = 14.dp,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(lineFraction)
                        .height(7.dp)
                        .clip(AppShapes.pill)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)),
                )
            }
        }
    }
}

/** 底栏样式预览：贴边导航栏 vs 悬浮胶囊导航栏。 */
@Composable
private fun MiniBottomNavPreview(floating: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = if (floating) 24.dp else 30.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MockArtworkCanvas(
                variant = 0,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(AppShapes.small),
            )
            MockArtworkCanvas(
                variant = 2,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(AppShapes.small),
            )
        }
        val icons = listOf(Icons.Filled.Home, Icons.Filled.Collections, Icons.Filled.Favorite, Icons.Filled.Person)
        if (floating) {
            Surface(
                shape = AppShapes.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .height(26.dp),
            ) {
                MiniNavIconsRow(icons = icons)
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(26.dp),
            ) {
                MiniNavIconsRow(icons = icons)
            }
        }
    }
}

@Composable
private fun MiniNavIconsRow(icons: List<ImageVector>) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        icons.forEachIndexed { idx, icon ->
            val active = idx == 0
            Box(
                modifier = Modifier
                    .clip(AppShapes.pill)
                    .background(
                        if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    )
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

/** 作品卡片预览：完整信息卡片（带标题作者行）vs 纯图紧凑卡片（同高度展示更多封面）。 */
@Composable
private fun MiniIllustCardsPreview(compact: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MiniCardSample(variant = 0, coverHeight = if (compact) 58.dp else 64.dp, compact = compact)
            if (compact) {
                MiniCardSample(variant = 2, coverHeight = 38.dp, compact = true)
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MiniCardSample(variant = 1, coverHeight = if (compact) 46.dp else 56.dp, compact = compact)
            if (compact) {
                MiniCardSample(variant = 3, coverHeight = 50.dp, compact = true)
            }
        }
    }
}

@Composable
private fun MiniCardSample(
    variant: Int,
    coverHeight: Dp,
    compact: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        MockArtworkCanvas(
            variant = variant,
            modifier = Modifier
                .fillMaxWidth()
                .height(coverHeight),
        )
        if (!compact) {
            Column(
                modifier = Modifier.padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(5.dp)
                        .clip(AppShapes.pill)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(4.dp)
                            .clip(AppShapes.pill)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                    )
                }
            }
        }
    }
}

/** 纯本地 Canvas 绘制插画风微缩封面，零网络依赖且亮暗主题下均具辨识度。 */
@Composable
private fun MockArtworkCanvas(
    variant: Int,
    modifier: Modifier = Modifier,
) {
    val palettes = listOf(
        Triple(Color(0xFF4F86F7), Color(0xFFA8D0FF), Color(0xFF284B8C)),
        Triple(Color(0xFFE06D94), Color(0xFFFFC1B6), Color(0xFF7D3456)),
        Triple(Color(0xFF3FA796), Color(0xFFAEE6D9), Color(0xFF1F5D55)),
        Triple(Color(0xFF7B61FF), Color(0xFFCBB8FF), Color(0xFF3E2D8C)),
    )
    val (topColor, bottomColor, hillColor) = palettes[variant % palettes.size]
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.verticalGradient(listOf(topColor, bottomColor)),
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.72f),
            radius = size.minDimension * 0.16f,
            center = Offset(size.width * 0.72f, size.height * 0.28f),
        )
        val hill = Path().apply {
            moveTo(0f, size.height)
            lineTo(0f, size.height * 0.72f)
            quadraticTo(
                size.width * 0.35f,
                size.height * 0.45f,
                size.width * 0.72f,
                size.height * 0.68f,
            )
            quadraticTo(
                size.width * 0.88f,
                size.height * 0.76f,
                size.width,
                size.height * 0.62f,
            )
            lineTo(size.width, size.height)
            close()
        }
        drawPath(hill, color = hillColor.copy(alpha = 0.75f))
    }
}
