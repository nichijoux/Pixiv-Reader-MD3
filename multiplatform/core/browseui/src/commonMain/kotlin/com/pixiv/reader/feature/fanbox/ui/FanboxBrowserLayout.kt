package com.pixiv.reader.feature.fanbox.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun FanboxBrowserLayout(
    title: String,
    progress: Int,
    canGoBack: Boolean,
    onHistoryBack: () -> Unit,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onExternal: (() -> Unit)?,
    browser: @Composable () -> Unit,
) {
    val haptic = rememberHapticCue()
    BackHandler(enabled = canGoBack, onBack = onHistoryBack)

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = title,
                onBack = onBack,
                singleLineOverflow = TextOverflow.Ellipsis,
                actions = {
                    IconButton(onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onReload()
                    }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(Res.string.fanbox_web_refresh))
                    }
                    if (onExternal != null) {
                        IconButton(onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onExternal()
                        }) {
                            Icon(Icons.Filled.OpenInBrowser, contentDescription = stringResource(Res.string.fanbox_web_open_external))
                        }
                    }
                },
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            browser()
            val motion = MaterialTheme.motionScheme
            AnimatedVisibility(
                visible = progress in 1..99,
                enter = fadeIn(motion.fastEffectsSpec()),
                exit = fadeOut(motion.fastEffectsSpec()),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                LinearProgressIndicator(
                    progress = { (progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
