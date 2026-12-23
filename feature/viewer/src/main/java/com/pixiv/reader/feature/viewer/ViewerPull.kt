package com.pixiv.reader.feature.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import kotlin.math.abs
import kotlinx.coroutines.launch

internal class ViewerPull(val modifier: Modifier, val dragging: Boolean, val scrimAlpha: Float)

@Composable
internal fun rememberViewerPull(pullDismissEnabled: Boolean, onBack: () -> Unit): ViewerPull {
    val haptic = rememberHapticCue()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dismissVelocityPx = with(density) { 900.dp.toPx() }
    val dismissOffsetY = remember { Animatable(0f) }
    var isDraggingToDismiss by remember { mutableStateOf(false) }
    val onBackState by rememberUpdatedState(onBack)

    LaunchedEffect(pullDismissEnabled) {
        if (!pullDismissEnabled && (isDraggingToDismiss || dismissOffsetY.value != 0f)) {
            isDraggingToDismiss = false
            dismissOffsetY.snapTo(0f)
        }
    }
    val dismissProgress = computeDismissProgress(dismissOffsetY.value, dismissThresholdPx)
    val dismissScale = computeDismissScale(dismissProgress)
    val dismissScrimAlpha = computeDismissScrimAlpha(dismissProgress)

    val modifier = Modifier
        .graphicsLayer {
            translationY = dismissOffsetY.value
            scaleX = dismissScale
            scaleY = dismissScale
        }
        .pointerInput(pullDismissEnabled) {
            if (!pullDismissEnabled) return@pointerInput
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var pointerId = down.id
                var totalDx = 0f
                var totalDy = 0f
                var locked = false
                var currentOffset = dismissOffsetY.value
                val velocityTracker = VelocityTracker()
                velocityTracker.addPosition(down.uptimeMillis, down.position)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.size > 1) break
                        val change = event.changes.firstOrNull { it.id == pointerId }
                            ?: event.changes.firstOrNull()
                            ?: break
                        pointerId = change.id
                        if (!change.pressed) {
                            if (locked) {
                                val velocityY = velocityTracker.calculateVelocity().y
                                if (shouldDismissOnRelease(currentOffset, velocityY, dismissThresholdPx, dismissVelocityPx)) {
                                    haptic(PixivHaptics.HapticCue.SELECT)
                                    isDraggingToDismiss = false
                                    onBackState()
                                } else {
                                    isDraggingToDismiss = false
                                    scope.launch {
                                        dismissOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                    }
                                }
                            }
                            break
                        }
                        if (!locked && change.isConsumed) break
                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y
                        if (!locked) {
                            if (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy)) break
                            if (totalDy > touchSlop && totalDy > abs(totalDx) * 1.3f) {
                                locked = true
                                isDraggingToDismiss = true
                            }
                        }
                        if (locked) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            currentOffset = (currentOffset + delta.y).coerceAtLeast(0f)
                            val snapTarget = currentOffset
                            scope.launch { dismissOffsetY.snapTo(snapTarget) }
                        }
                    }
                } finally {
                    if (locked && isDraggingToDismiss) {
                        isDraggingToDismiss = false
                        scope.launch {
                            dismissOffsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                }
            }
        }
    return ViewerPull(modifier, isDraggingToDismiss, dismissScrimAlpha)
}
