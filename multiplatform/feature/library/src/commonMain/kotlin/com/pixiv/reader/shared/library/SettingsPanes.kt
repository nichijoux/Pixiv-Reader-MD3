package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.*
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

internal val Preferences.themeMode get() = when (theme) {
    "light" -> ThemeMode.LIGHT
    "dark" -> ThemeMode.DARK
    else -> ThemeMode.FOLLOW_SYSTEM
}

@Composable
internal fun categorySummary(category: MeSettingsCategory, prefs: Preferences): String = when (category) {
    MeSettingsCategory.APPEARANCE -> appearanceSummary(prefs.themeMode, prefs.language)
    MeSettingsCategory.BROWSE -> browseSummary(
        ViewerOrientation.from(prefs.viewerOrientation), FollowSortMode.from(prefs.followSortMode),
    )
    MeSettingsCategory.NETWORK -> stringResource(Res.string.network_summary)
    MeSettingsCategory.TRANSLATION -> translationSettingsSummary(LocalApp.current.translations.settings.collectAsState().value)
    MeSettingsCategory.PRIVACY -> privacySummary(prefs.hideAdult, prefs.hideAi)
    MeSettingsCategory.DESKTOP_WALLPAPER -> if (prefs.autoWallpaper) {
        wallpaperSummary(AutoWallpaperInterval.from(prefs.wallpaperInterval))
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
        storageSummary(display, directory)
    }
    MeSettingsCategory.ABOUT -> stringResource(Res.string.me_settings_about_summary, LocalApp.current.actions.version)
}
