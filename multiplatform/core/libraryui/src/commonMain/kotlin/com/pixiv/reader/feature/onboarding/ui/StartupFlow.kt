package com.pixiv.reader.feature.onboarding.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.StartupStage
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.datastore.SettingsSnapshot
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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

@Composable
internal fun SetupFooter(error: String?, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(
                modifier = Modifier.widthIn(max = MAX_CONTENT_WIDTH_DP.dp).fillMaxWidth()
                    .navigationBarsPadding().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (!error.isNullOrBlank()) {
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SetupAction(
    label: String,
    enabled: Boolean,
    loading: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = AppShapes.pill,
        modifier = modifier.height(48.dp).pressScale(interaction),
    ) {
        if (loading) {
            LoadingIndicator(modifier = Modifier.size(Sizes.s20), color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(Spacing.sm))
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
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
