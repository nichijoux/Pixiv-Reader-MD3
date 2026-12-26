package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.feature.onboarding.ui.AppearanceSetupMode
import com.pixiv.reader.feature.onboarding.ui.DesktopAppearance
import com.pixiv.reader.feature.onboarding.ui.AppearanceWizard
import com.pixiv.reader.feature.onboarding.ui.appearanceDraft
import com.pixiv.reader.feature.onboarding.ui.changes
import com.pixiv.reader.shared.Library
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.LocalApp

@Composable
fun FirstAppearance(library: Library, saved: Preferences) {
    AppearanceWizard(AppearanceSetupMode.STARTUP, DesktopAppearance, saved.settings.appearanceDraft()) { draft ->
        library.finishAppearance(draft?.themeMode?.preferenceName, draft?.appLanguage)
    }
}

@Composable
internal fun AppearancePreferences(saved: Preferences, onExit: () -> Unit) {
    val app = LocalApp.current
    AppearanceWizard(AppearanceSetupMode.SETTINGS, DesktopAppearance, saved.settings.appearanceDraft(), onExit = onExit) { draft ->
        if (draft != null) app.changePreferences { it.withSettings(draft.changes()) }
        onExit()
    }
}
