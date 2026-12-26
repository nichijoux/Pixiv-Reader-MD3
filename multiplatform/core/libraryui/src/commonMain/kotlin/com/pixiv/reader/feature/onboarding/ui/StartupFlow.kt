package com.pixiv.reader.feature.onboarding.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.pixiv.reader.core.datastore.SettingsSnapshot
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.shared.design.localizedString
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.StartupStage

@Composable
fun ReaderEnvironment(
    settings: SettingsSnapshot,
    host: AppearanceHost,
    systemDark: Boolean,
    window: @Composable (Boolean, @Composable () -> Unit) -> Unit = { _, body -> body() },
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scaled = settings.fontOverride?.let { Density(density.density, it) } ?: density
    val dark = settings.theme.isDark(systemDark)
    CompositionLocalProvider(
        LocalAppearanceHost provides host,
        LocalDensity provides scaled,
        LocalColorStyleEnabled provides settings.colorful,
        LocalBottomNavBarStyle provides settings.navigation,
    ) {
        host.Theme(dark, settings.dynamicColor) { window(dark, content) }
    }
}

internal class SetupSave(private val scope: CoroutineScope) {
    var saving by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    fun submit(commit: suspend () -> Unit) {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            try {
                commit()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                saving = false
            }
        }
    }
}

@Composable
fun StartupFlow(
    stage: StartupStage,
    mainModifier: Modifier = Modifier,
    scope: CoroutineScope,
    onAccept: suspend () -> Unit,
    onDecline: () -> Unit,
    appearance: AppearanceSetupDraft,
    onSaveAppearance: suspend (AppearanceSetupDraft?) -> Unit,
    main: @Composable BoxScope.() -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val acceptance = remember(scope) { SetupSave(scope) }
    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
        },
        label = "startupStage",
    ) { current ->
        when (current) {
            StartupStage.DISCLAIMER -> DisclaimerScreen(
                mode = DisclaimerMode.REQUIRED,
                saving = acceptance.saving,
                errorMessage = if (acceptance.failed) localizedString(Res.string.disclaimer_save_failed) else null,
                onAccept = { acceptance.submit(onAccept) },
                onDecline = onDecline,
            )
            StartupStage.APPEARANCE_SETUP -> AppearanceWizard(
                mode = AppearanceSetupMode.STARTUP,
                host = LocalAppearanceHost.current,
                initialDraft = appearance,
                scope = scope,
                commit = onSaveAppearance,
            )
            StartupStage.READY -> {
                // 系统栏留给主导航和沉浸式阅读器分别处理。
                Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
                    Box(mainModifier.fillMaxSize().padding(padding), content = main)
                }
            }
        }
    }
}
