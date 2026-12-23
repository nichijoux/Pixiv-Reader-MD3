package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupDraft
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupMode
import com.pixiv.reader.feature.onboarding.ui.DesktopAppearance
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupScreen
import com.pixiv.reader.shared.Library
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.appearance_setup_save_failed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val ThemeMode.preferenceName get() = when (this) {
    ThemeMode.LIGHT -> "light"
    ThemeMode.DARK -> "dark"
    ThemeMode.FOLLOW_SYSTEM -> "system"
}

@Composable
fun FirstAppearance(library: Library, saved: Preferences) {
    AppearanceWizard(AppearanceSetupMode.STARTUP, saved) { draft ->
        library.finishAppearance(draft?.themeMode?.preferenceName, draft?.appLanguage)
    }
}

@Composable
internal fun AppearancePreferences(saved: Preferences, onExit: () -> Unit) {
    val app = LocalApp.current
    AppearanceWizard(AppearanceSetupMode.SETTINGS, saved, onExit) { draft ->
        if (draft != null) app.changePreferences {
            it.copy(
                language = draft.appLanguage,
                theme = draft.themeMode.preferenceName,
                colorful = draft.colorStyleEnabled,
                bottomNavBarStyle = draft.bottomNavBarStyle.value,
                compact = draft.illustCompactCard,
                portraitColumns = draft.waterfallColumnsPortrait,
                columns = draft.waterfallColumnsLandscape,
            )
        }
        onExit()
    }
}

@Composable
private fun AppearanceWizard(
    mode: AppearanceSetupMode,
    saved: Preferences,
    onExit: () -> Unit = {},
    commit: suspend (AppearanceSetupDraft?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun save(draft: AppearanceSetupDraft?) {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            try {
                commit(draft)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                saving = false
            }
        }
    }
    AppearanceSetupScreen(
        host = DesktopAppearance,
        mode = mode,
        initialDraft = AppearanceSetupDraft(
            appLanguage = saved.language,
            themeMode = saved.themeMode,
            dynamicColor = false,
            colorStyleEnabled = saved.colorful,
            bottomNavBarStyle = BottomNavBarStyle.from(saved.bottomNavBarStyle),
            illustCompactCard = saved.compact,
            waterfallColumnsPortrait = saved.effectivePortraitColumns,
            waterfallColumnsLandscape = saved.columns,
        ),
        saving = saving,
        errorMessageRes = if (failed) Res.string.appearance_setup_save_failed else null,
        onApply = ::save,
        onSkip = { save(null) },
        onBack = onExit,
    )
}
