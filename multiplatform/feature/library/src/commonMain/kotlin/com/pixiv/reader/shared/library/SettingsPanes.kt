package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.*
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

internal val desktopCategories = MeSettingsCategory.entries

internal val Preferences.themeMode get() = when (theme) {
    "light" -> ThemeMode.LIGHT
    "dark" -> ThemeMode.DARK
    else -> ThemeMode.FOLLOW_SYSTEM
}

@Composable
internal fun categorySummary(category: MeSettingsCategory, prefs: Preferences): String = when (category) {
    MeSettingsCategory.APPEARANCE -> themeModeLabel(prefs.themeMode) + " · " + appearanceLanguageLabel(prefs.language)
    MeSettingsCategory.BROWSE -> viewerOrientationLabel(ViewerOrientation.from(prefs.viewerOrientation)) +
        " · " + followSortModeLabel(FollowSortMode.from(prefs.followSortMode))
    MeSettingsCategory.NETWORK -> stringResource(Res.string.network_summary)
    MeSettingsCategory.TRANSLATION -> translationSettingsSummary(LocalApp.current.catalog.translations.settings.collectAsState().value)
    MeSettingsCategory.PRIVACY -> buildList {
        if (prefs.hideAdult) add(stringResource(Res.string.me_settings_filter_r18_short))
        if (prefs.hideAi) add(stringResource(Res.string.me_settings_filter_ai_short))
    }.joinToString(" · ").ifBlank { stringResource(Res.string.me_settings_privacy_summary_none) }
    MeSettingsCategory.DESKTOP_WALLPAPER -> if (prefs.autoWallpaper) {
        stringResource(Res.string.me_settings_desktop_summary_wallpaper_on,
            autoWallpaperIntervalLabel(AutoWallpaperInterval.from(prefs.wallpaperInterval)))
    } else stringResource(Res.string.desktop_wallpaper_disabled)
    MeSettingsCategory.STORAGE -> {
        val app = LocalApp.current
        val size by produceState<Long?>(null, app.library) {
            value = try {
                app.library.previewBytes()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val display = size?.let { com.pixiv.reader.feature.user.data.storageSize(it) }
            ?: stringResource(Res.string.me_cache_calculating)
        val directory = prefs.outputFolder.ifBlank { app.actions.defaultOutput }.replace('\\', '/').substringAfterLast('/')
        stringResource(Res.string.me_cache_size, display) + " · " + directory
    }
    MeSettingsCategory.ABOUT -> stringResource(Res.string.me_settings_about_summary, LocalApp.current.actions.version)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DesktopSettings(
    initial: String,
    allowSwitch: Boolean,
    unsaved: Boolean,
    body: @Composable ColumnScope.(MeSettingsCategory, PaddingValues) -> Unit,
) {
    val app = LocalApp.current
    var selected by rememberSaveable(initial) { mutableStateOf(initial) }
    val active = desktopCategories.firstOrNull { it.routeValue == selected } ?: MeSettingsCategory.APPEARANCE
    var discard by remember { mutableStateOf(false) }
    val exit: () -> Unit = { if (unsaved) discard = true else app.back() }
    BackHandler(unsaved, exit)
    if (discard) ConfirmDialog(
        title = stringResource(Res.string.me_unsaved_discard_title),
        message = stringResource(Res.string.me_unsaved_discard_message),
        confirmText = stringResource(Res.string.me_unsaved_discard_action),
        variant = ConfirmDialogVariant.DANGER,
        onConfirm = { discard = false; app.back() },
        onDismiss = { discard = false },
    )
    Scaffold(
        topBar = { BackTopAppBar(title = stringResource(active.titleRes), onBack = exit) },
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.statusBars,
    ) { padding ->
        SettingsPanes(
            activeCategory = active,
            allowCategorySwitch = allowSwitch,
            categories = desktopCategories,
            onSelect = { selected = it.routeValue },
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) { category, contentPadding ->
            Column(Modifier.fillMaxSize()) { body(category, contentPadding) }
        }
    }
}
