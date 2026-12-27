package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.feature.user.data.storageSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.input.SelectionFeedback
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

enum class MeSettingsCategory(
    val routeValue: String,
    val titleRes: UiStringId,
    internal val icon: ImageVector,
    internal val accent: Color,
) {
    APPEARANCE("appearance", Res.string.me_settings_appearance_title, Icons.Filled.Palette, SettingAccentViolet),
    BROWSE("browse", Res.string.me_settings_browse_title, Icons.Filled.Tune, SettingAccentBlue),
    TRANSLATION("translation", Res.string.me_settings_translation_title, Icons.Filled.Translate, SettingAccentAmber),
    NETWORK("network", Res.string.network_title, Icons.Filled.Language, SettingAccentTeal),
    PRIVACY("privacy", Res.string.me_settings_privacy_title, Icons.Filled.Shield, SettingAccentPink),
    DESKTOP_WALLPAPER("desktop_wallpaper", Res.string.me_settings_desktop_wallpaper_title, Icons.Filled.Wallpaper, SettingAccentOrange),
    STORAGE("storage", Res.string.me_settings_storage_title, Icons.Filled.FolderCopy, SettingAccentTeal),
    ABOUT("about", Res.string.me_settings_about_title, Icons.Filled.Info, SettingAccentGreen);

    fun visibleCategories(allowSwitch: Boolean): List<MeSettingsCategory> =
        if (allowSwitch) entries else listOf(this)

    companion object {
        fun parse(raw: String?): MeSettingsCategory =
            entries.firstOrNull { it.routeValue == raw } ?: APPEARANCE
    }
}

@Composable
fun appearanceSummary(theme: ThemeMode, language: String): String =
    "${themeModeLabel(theme)} · ${appearanceLanguageLabel(language)}"

@Composable
fun browseSummary(orientation: ViewerOrientation, sort: FollowSortMode): String =
    "${viewerOrientationLabel(orientation)} · ${followSortModeLabel(sort)}"

@Composable
fun privacySummary(hideR18: Boolean, hideAi: Boolean, lock: Boolean = false, privacy: Boolean = false): String =
    buildList {
        if (hideR18) add(stringResource(Res.string.me_settings_filter_r18_short))
        if (hideAi) add(stringResource(Res.string.me_settings_filter_ai_short))
        if (lock) add(stringResource(Res.string.me_app_lock_title))
        if (privacy) add(stringResource(Res.string.me_privacy_screen_title))
    }.joinToString(" · ").ifBlank { stringResource(Res.string.me_settings_privacy_summary_none) }

@Composable
fun wallpaperSummary(interval: AutoWallpaperInterval): String =
    stringResource(Res.string.me_settings_desktop_summary_wallpaper_on, autoWallpaperIntervalLabel(interval))

@Composable
fun storageSummary(bytes: Long?, directory: String): String {
    val size = bytes?.let(::storageSize) ?: stringResource(Res.string.me_cache_calculating)
    return "${stringResource(Res.string.me_cache_size, size)} · $directory"
}

fun settingsCategoryPaneWidth(availableWidth: Dp, allowCategorySwitch: Boolean): Dp {
    if (!allowCategorySwitch || classifyWindowWidth(availableWidth.value.toInt()) != WindowSizeClass.Expanded) {
        return 0.dp
    }
    return (availableWidth * 0.32f).coerceIn(272.dp, 320.dp)
}

@Composable
fun SettingsPage(
    activeCategory: MeSettingsCategory,
    allowCategorySwitch: Boolean,
    onSelect: (MeSettingsCategory) -> Unit,
    hasUnsavedDraft: Boolean,
    onDiscardDrafts: () -> Unit,
    onBack: () -> Unit,
    notifications: @Composable (Modifier) -> Unit = {},
    embedded: Boolean = false,
    content: @Composable (category: MeSettingsCategory, requestExit: (() -> Unit) -> Unit) -> Unit,
) {
    var pendingExit by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun requestExit(exit: () -> Unit) {
        if (pendingExit != null) return
        if (hasUnsavedDraft) pendingExit = exit else {
            onDiscardDrafts()
            exit()
        }
    }
    BackHandler(enabled = embedded || hasUnsavedDraft) { requestExit(onBack) }
    if (embedded) {
        SettingsDetail(activeCategory) { content(it, ::requestExit) }
    } else {
        Scaffold(
            topBar = {
                BackTopAppBar(title = stringResource(activeCategory.titleRes), onBack = { requestExit(onBack) })
            },
            snackbarHost = { notifications(Modifier.navigationBarsPadding()) },
            containerColor = MaterialTheme.colorScheme.surface,
            contentWindowInsets = WindowInsets.statusBars,
            modifier = Modifier.fillMaxSize(),
        ) { padding ->
            SettingsPanes(
                activeCategory = activeCategory,
                allowCategorySwitch = allowCategorySwitch,
                onSelect = onSelect,
                categories = activeCategory.visibleCategories(allowCategorySwitch),
                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            ) { _, _ ->
                SettingsDetail(activeCategory) { content(it, ::requestExit) }
            }
        }
    }
    pendingExit?.let { exit ->
        ConfirmDialog(
            title = stringResource(Res.string.me_unsaved_discard_title),
            message = stringResource(Res.string.me_unsaved_discard_message),
            confirmText = stringResource(Res.string.me_unsaved_discard_action),
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                if (pendingExit !== exit) return@ConfirmDialog
                pendingExit = null
                onDiscardDrafts()
                exit()
            },
            onDismiss = { pendingExit = null },
        )
    }
}

@Composable
internal fun SettingsPanes(
    activeCategory: MeSettingsCategory?,
    allowCategorySwitch: Boolean,
    onSelect: (MeSettingsCategory) -> Unit,
    modifier: Modifier,
    categories: List<MeSettingsCategory>,
    onOverview: (() -> Unit)? = null,
    detail: @Composable (twoPane: Boolean, detailWidth: Dp) -> Unit,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        // 主导航已占用部分宽度。中等窗口收紧分类栏，让右侧仍能容纳手机宽度的设置表单。
        val categoryWidth = when {
            onOverview == null -> settingsCategoryPaneWidth(maxWidth, allowCategorySwitch)
            !allowCategorySwitch || currentWindowSizeClass() == WindowSizeClass.Compact || maxWidth < 500.dp -> 0.dp
            else -> (maxWidth * 0.32f).coerceIn(192.dp, 320.dp)
        }
        val twoPane = categoryWidth > 0.dp
        val detailWidth = (maxWidth - categoryWidth).coerceAtMost(MAX_CONTENT_WIDTH_DP.dp)
        val firstIndex = (categories.indexOf(activeCategory) + if (onOverview == null) 0 else 1).coerceAtLeast(0)
        val categoryList = rememberLazyListState(initialFirstVisibleItemIndex = firstIndex)
        Row(Modifier.widthIn(max = MAX_CONTENT_WIDTH_DP.dp + categoryWidth).fillMaxSize()) {
            if (twoPane) {
                val inset = if (categoryWidth < 240.dp) Spacing.sm else Spacing.lg
                LazyColumn(
                    state = categoryList,
                    modifier = Modifier.width(categoryWidth).fillMaxHeight().selectableGroup(),
                    contentPadding = settingsPadding(inset),
                ) {
                    item { SectionTitle(stringResource(Res.string.me_section_settings)) }
                    if (onOverview != null) {
                        item(key = "overview") {
                            SettingsTab(
                                icon = Icons.Filled.Person,
                                title = stringResource(Res.string.me_settings_overview),
                                accent = SettingAccentBlue,
                                active = activeCategory == null,
                                onClick = onOverview,
                            )
                        }
                    }
                    items(categories, key = { it.routeValue }) { entry ->
                        SettingsTab(
                            icon = entry.icon,
                            title = stringResource(entry.titleRes),
                            accent = entry.accent,
                            active = entry == activeCategory,
                            onClick = { onSelect(entry) },
                        )
                    }
                }
                VerticalDivider()
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                detail(twoPane, detailWidth)
            }
        }
    }
}

@Composable
private fun SettingsTab(
    icon: ImageVector,
    title: String,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit,
) {
    // 只过渡透明度，避免与透明黑插值时选中底色先变灰再恢复。
    val highlight = MaterialTheme.colorScheme.secondaryContainer
    val highlightAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "settingsCategoryBg",
    )
    SelectionFeedback(AppShapes.large) { feedback ->
        MeRow(
            icon = icon,
            title = title,
            accent = accent,
            modifier = feedback
                .clip(AppShapes.large)
                .drawBehind { drawRect(highlight, alpha = highlightAlpha.coerceIn(0f, 1f)) }
                .semantics {
                    selected = active
                    role = Role.Tab
                },
            onClick = onClick,
        )
    }
}

@Composable
private fun settingsPadding(horizontal: Dp) = PaddingValues(
    start = horizontal,
    top = Spacing.md,
    end = horizontal,
    bottom = Spacing.xl + LocalNavBarBottomPadding.current +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
)

@Composable
private fun SettingsDetail(
    activeCategory: MeSettingsCategory,
    content: @Composable (MeSettingsCategory) -> Unit,
) {
    val detailStates = rememberSaveableStateHolder()
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = activeCategory,
        transitionSpec = {
            fadeIn(motionScheme.fastEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())
        },
        label = "settingsDetailSwitch",
    ) { category ->
        detailStates.SaveableStateProvider(category.routeValue) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = settingsPadding(Spacing.lg)) {
                item(key = category.routeValue) { content(category) }
            }
        }
    }
}
