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
import androidx.compose.ui.Modifier

enum class StartupStage {
    DISCLAIMER,
    APPEARANCE_SETUP,
    READY;

    companion object {
        fun from(disclaimerAccepted: Boolean, appearanceReady: Boolean): StartupStage = when {
            !disclaimerAccepted -> DISCLAIMER
            !appearanceReady -> APPEARANCE_SETUP
            else -> READY
        }
    }
}

@Composable
fun StartupFlow(
    stage: StartupStage,
    mainModifier: Modifier = Modifier,
    disclaimer: @Composable () -> Unit,
    appearance: @Composable () -> Unit,
    main: @Composable BoxScope.() -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
        },
        label = "startupStage",
    ) { current ->
        when (current) {
            StartupStage.DISCLAIMER -> disclaimer()
            StartupStage.APPEARANCE_SETUP -> appearance()
            StartupStage.READY -> {
                // 系统栏留给主导航和沉浸式阅读器分别处理。
                Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
                    Box(mainModifier.fillMaxSize().padding(padding), content = main)
                }
            }
        }
    }
}
