package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.state.ReaderFontSizeRange
import com.pixiv.reader.feature.reader.state.ReaderPrefsState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal class ReaderGestureInput(val modifier: Modifier, val hud: Pair<ImageVector, String>?)

@Composable
internal fun readerGestureInput(
    prefs: ReaderPrefsState,
    controlsVisible: Boolean,
    onFontSizeChange: (Float, Boolean) -> Unit,
    onBrightnessChange: (Float, Boolean) -> Unit,
): ReaderGestureInput {
    val haptic = rememberHapticCue()
    val changeFont by rememberUpdatedState(onFontSizeChange)
    val changeBrightness by rememberUpdatedState(onBrightnessChange)
    val currentBarsVisible by rememberUpdatedState(controlsVisible)
    var gestureHud by remember { mutableStateOf<Pair<ImageVector, String>?>(null) }
    var gestureHudActive by remember { mutableStateOf(false) }
    LaunchedEffect(gestureHud, gestureHudActive) {
        if (gestureHud != null && !gestureHudActive) {
            delay(800)
            gestureHud = null
        }
    }
    val currentManualBrightness by rememberUpdatedState(prefs.manualBrightness)
    val currentFontSize by rememberUpdatedState(prefs.fontSize)
    val currentPageMode by rememberUpdatedState(prefs.pageMode)

    // 翻页模式的左边缘纵滑调亮度，所有模式支持双指缩放字号。手势结束时才写入设置。
    val modifier = Modifier.pointerInput(Unit) {
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val startInLeftEdge = down.position.x < size.width * 0.16f
            var totalDx = 0f
            var totalDy = 0f
            var mode = 0 // 0=未定 1=亮度 2=捏合字号
            var dragBrightness = currentManualBrightness.coerceIn(ReaderManualBrightnessRange)
            var pinchStartSize = currentFontSize
            var pinchScale = 1f
            var lastAppliedSize = currentFontSize
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (currentBarsVisible) break

                    if (pressed.size >= 2) {
                        val zoom = event.calculateZoom()
                        if (zoom != 1f) {
                            pinchScale *= zoom
                            if (mode == 0 && abs(pinchScale - 1f) > 0.04f) {
                                mode = 2
                                pinchStartSize = currentFontSize
                                lastAppliedSize = pinchStartSize
                                gestureHudActive = true
                            }
                            if (mode == 2) {
                                event.changes.forEach { it.consume() }
                                val next = (pinchStartSize * pinchScale)
                                    .roundToInt()
                                    .toFloat()
                                    .coerceIn(ReaderFontSizeRange.start, ReaderFontSizeRange.endInclusive)
                                if (next != lastAppliedSize) {
                                    lastAppliedSize = next
                                    haptic(PixivHaptics.HapticCue.SELECT)
                                    changeFont(next, false)
                                }
                                gestureHud = Icons.Filled.FormatSize to "${next.roundToInt()} sp"
                            }
                        }
                        continue
                    }

                    if (mode == 2) break
                    if (!startInLeftEdge || currentPageMode == ReaderPageMode.SCROLL) continue
                    val change = pressed.firstOrNull { it.id == down.id } ?: continue
                    val delta = change.positionChange()
                    totalDx += delta.x
                    totalDy += delta.y
                    if (mode == 0) {
                        if (abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy)) break
                        if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx) * 1.4f) {
                            mode = 1
                            gestureHudActive = true
                        }
                    }
                    if (mode == 1) {
                        change.consume()
                        val step = -delta.y / (size.height * 0.65f).coerceAtLeast(1f)
                        dragBrightness = (dragBrightness + step).coerceIn(ReaderManualBrightnessRange)
                        changeBrightness(dragBrightness, false)
                        val pct = ((dragBrightness / READER_BRIGHTNESS_MAX_MANUAL) * 100f).roundToInt().coerceIn(5, 100)
                        gestureHud = Icons.Filled.Brightness6 to "$pct%"
                    }
                }
            } finally {
                if (mode == 1) changeBrightness(dragBrightness, true)
                else if (mode == 2) changeFont(lastAppliedSize, true)
                if (mode != 0) gestureHudActive = false
            }
        }
    }
    return ReaderGestureInput(modifier, gestureHud)
}

@Composable
internal fun BoxScope.ReaderGestureHud(input: ReaderGestureInput) {
    val chromeMotion = MaterialTheme.motionScheme
    val gestureHud = input.hud
    AnimatedVisibility(
        visible = gestureHud != null,
        enter = fadeIn(chromeMotion.fastEffectsSpec()),
        exit = fadeOut(chromeMotion.fastEffectsSpec()),
        modifier = Modifier.align(Alignment.Center),
    ) {
        gestureHud?.let { (icon, text) ->
            Row(
                modifier = Modifier
                    .clip(AppShapes.pill)
                    .background(ImageScrim)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.smPlus),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(Sizes.s20))
                Text(text, style = MaterialTheme.typography.titleSmall, color = Color.White)
            }
        }
    }
}
