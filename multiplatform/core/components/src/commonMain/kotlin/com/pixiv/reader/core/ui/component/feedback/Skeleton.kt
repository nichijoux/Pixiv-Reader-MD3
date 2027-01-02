package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Durations
import com.pixiv.reader.core.ui.theme.Spacing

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

@Composable
fun SkeletonBlock(modifier: Modifier, color: () -> Color, shape: Shape) {
    Box(modifier.clip(shape).drawBehind { drawRect(color()) })
}

@Composable
fun SkeletonLine(modifier: Modifier, color: () -> Color, height: Dp = 12.dp) {
    SkeletonBlock(modifier.height(height), color, AppShapes.tiny)
}

@Composable
fun SkeletonTagRow(color: () -> Color, count: Int) {
    Row(
        modifier = Modifier.padding(top = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
    ) {
        repeat(count) { SkeletonBlock(Modifier.size(56.dp, 20.dp), color, AppShapes.cardSmall) }
    }
}
