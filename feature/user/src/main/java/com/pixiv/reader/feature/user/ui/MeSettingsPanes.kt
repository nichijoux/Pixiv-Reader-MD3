package com.pixiv.reader.feature.user.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R

enum class MeSettingsCategory(
    val routeValue: String,
    @param:StringRes val titleRes: UiStringId,
    internal val icon: ImageVector,
    internal val accent: Color,
) {
    APPEARANCE("appearance", R.string.me_settings_appearance_title, Icons.Filled.Palette, SettingAccentViolet),
    BROWSE("browse", R.string.me_settings_browse_title, Icons.Filled.Tune, SettingAccentBlue),
    TRANSLATION("translation", R.string.me_settings_translation_title, Icons.Filled.Translate, SettingAccentAmber),
    NETWORK("network", R.string.network_title, Icons.Filled.Language, SettingAccentTeal),
    PRIVACY("privacy", R.string.me_settings_privacy_title, Icons.Filled.Shield, SettingAccentPink),
    DESKTOP_WALLPAPER("desktop_wallpaper", R.string.me_settings_desktop_wallpaper_title, Icons.Filled.Wallpaper, SettingAccentOrange),
    STORAGE("storage", R.string.me_settings_storage_title, Icons.Filled.FolderCopy, SettingAccentTeal),
    ABOUT("about", R.string.me_settings_about_title, Icons.Filled.Info, SettingAccentGreen);

    companion object {
        fun parse(raw: String?): MeSettingsCategory =
            entries.firstOrNull { it.routeValue == raw } ?: APPEARANCE
    }
}

internal fun settingsCategoryPaneWidth(availableWidth: Dp, allowCategorySwitch: Boolean): Dp {
    if (!allowCategorySwitch || classifyWindowWidth(availableWidth.value.toInt()) != WindowSizeClass.Expanded) {
        return 0.dp
    }
    return (availableWidth * 0.32f).coerceIn(272.dp, 320.dp)
}

@Composable
internal fun SettingsPanes(
    activeCategory: MeSettingsCategory,
    allowCategorySwitch: Boolean,
    onSelect: (MeSettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
    categories: List<MeSettingsCategory> = MeSettingsCategory.entries,
    detail: @Composable (MeSettingsCategory, PaddingValues) -> Unit,
) {
    val detailStates = rememberSaveableStateHolder()
    val contentPadding = PaddingValues(
        start = Spacing.lg,
        top = Spacing.md,
        end = Spacing.lg,
        bottom = Spacing.xl + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    )
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        val categoryWidth = settingsCategoryPaneWidth(maxWidth, allowCategorySwitch)
        Row(Modifier.widthIn(max = MAX_CONTENT_WIDTH_DP.dp + categoryWidth).fillMaxSize()) {
            if (categoryWidth > 0.dp) {
                LazyColumn(
                    state = rememberLazyListState(initialFirstVisibleItemIndex = categories.indexOf(activeCategory).coerceAtLeast(0)),
                    modifier = Modifier.width(categoryWidth).fillMaxHeight().selectableGroup(),
                    contentPadding = contentPadding,
                ) {
                    item { SectionTitle(stringResource(R.string.me_section_settings)) }
                    items(categories, key = { it.routeValue }) { entry ->
                        val isActive = entry == activeCategory
                        val rowBg by animateColorAsState(
                            targetValue = if (isActive) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "settingsCategoryBg",
                        )
                        MeRow(
                            icon = entry.icon,
                            title = stringResource(entry.titleRes),
                            accent = entry.accent,
                            modifier = Modifier
                                .clip(AppShapes.large)
                                .background(rowBg)
                                .semantics {
                                    selected = isActive
                                    role = Role.Tab
                                },
                            onClick = { onSelect(entry) },
                        )
                    }
                }
                VerticalDivider()
            }
            val motionScheme = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = activeCategory,
                transitionSpec = {
                    fadeIn(motionScheme.fastEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())
                },
                label = "settingsDetailSwitch",
                modifier = Modifier.weight(1f),
            ) { category ->
                detailStates.SaveableStateProvider(category.routeValue) {
                    detail(category, contentPadding)
                }
            }
        }
    }
}
