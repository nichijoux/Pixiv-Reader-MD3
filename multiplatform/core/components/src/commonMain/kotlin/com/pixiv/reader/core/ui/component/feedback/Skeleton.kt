package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import com.pixiv.reader.core.ui.theme.Durations

internal val LocalSkeletonVisible = compositionLocalOf { true }

@Composable
fun skeletonPulseColor(label: String = "skeleton"): () -> Color {
    val base = MaterialTheme.colorScheme.surfaceVariant
    if (!LocalSkeletonVisible.current) return { base.copy(alpha = 0.35f) }
    val transition = rememberInfiniteTransition(label = label)
    val alpha = transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = Durations.SKELETON_PULSE_MS),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "${label}Alpha",
    )
    return remember(base, alpha) { { base.copy(alpha = alpha.value) } }
}

@Composable
fun SkeletonBlock(modifier: Modifier, color: () -> Color) {
    Box(modifier = modifier.drawBehind { drawRect(color()) })
}
