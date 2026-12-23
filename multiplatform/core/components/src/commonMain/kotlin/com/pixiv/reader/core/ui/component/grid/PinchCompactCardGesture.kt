package com.pixiv.reader.core.ui.component.grid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

internal const val PINCH_COMPACT_IN_THRESHOLD = 0.84f
internal const val PINCH_COMPACT_OUT_THRESHOLD = 1.19f
internal const val PINCH_COMPACT_MIN_SPAN_DELTA_DP = 24f

internal data class PinchCompactStep(
    val toggledTo: Boolean?,
    val visualScale: Float,
)

/**
 * 单次双指捏合/展开手势状态机：
 * - 捏合（缩放比 <= [PINCH_COMPACT_IN_THRESHOLD]）切换至纯图紧凑卡片（`true`）；
 * - 展开（缩放比 >= [PINCH_COMPACT_OUT_THRESHOLD]）切换至完整信息卡片（`false`）；
 * - 叠加最小绝对间距变化 [minSpanDeltaPx] 过滤双指紧贴时的抖动误触，每次手势最多触发一次。
 */
internal class PinchCompactGestureTracker {
    var triggered: Boolean = false
        private set

    private var initialSpan: Float = 0f
    private var cumulativeZoom: Float = 1f

    fun onSample(
        currentSpan: Float,
        zoomChange: Float,
        currentCompact: Boolean,
        minSpanDeltaPx: Float,
    ): PinchCompactStep {
        if (!currentSpan.isFinite() || currentSpan <= 1f || !zoomChange.isFinite() || zoomChange <= 0f) {
            return PinchCompactStep(
                toggledTo = null,
                visualScale = computePinchVisualScale(cumulativeZoom, currentCompact, triggered),
            )
        }
        if (initialSpan <= 0f) {
            initialSpan = currentSpan
            cumulativeZoom = 1f
            return PinchCompactStep(toggledTo = null, visualScale = 1f)
        }

        cumulativeZoom = (cumulativeZoom * zoomChange).coerceIn(0.4f, 2.5f)
        val effectiveSpanDelta = abs(initialSpan * (cumulativeZoom - 1f))
        if (!triggered && effectiveSpanDelta >= minSpanDeltaPx) {
            if (cumulativeZoom <= PINCH_COMPACT_IN_THRESHOLD && !currentCompact) {
                triggered = true
                return PinchCompactStep(toggledTo = true, visualScale = 1f)
            }
            if (cumulativeZoom >= PINCH_COMPACT_OUT_THRESHOLD && currentCompact) {
                triggered = true
                return PinchCompactStep(toggledTo = false, visualScale = 1f)
            }
        }
        return PinchCompactStep(
            toggledTo = null,
            visualScale = computePinchVisualScale(cumulativeZoom, currentCompact, triggered),
        )
    }
}

/** 捏合过程中的阻尼弹性缩放反馈；有效方向幅度更大，已在目标态时仅保留轻微边界阻力。 */
internal fun computePinchVisualScale(
    cumulativeZoom: Float,
    currentCompact: Boolean,
    triggered: Boolean,
): Float {
    if (triggered || !cumulativeZoom.isFinite()) return 1f
    val delta = cumulativeZoom - 1f
    if (delta == 0f) return 1f
    val absDelta = abs(delta)
    val effectiveDirection = (delta < 0f && !currentCompact) || (delta > 0f && currentCompact)
    val maxAmp = if (effectiveDirection) 0.08f else 0.03f
    val knee = if (effectiveDirection) 0.20f else 0.25f
    val offset = maxAmp * (absDelta / (absDelta + knee))
    return if (delta < 0f) 1f - offset else 1f + offset
}

/**
 * 为瀑布流挂载双指捏合/展开切换卡片样式的手势：
 * - 单指滚动、点击、长按与横滑切页零干预；仅双指触控在 `Initial` 阶段消费以防止卡片误点与列表跳动；
 * - 常态（scale == 1f）跳过硬件图层分配，保持高速滚动零额外开销。
 */
@Composable
fun Modifier.pinchToToggleCompactCard(enabled: Boolean): Modifier {
    if (!enabled) return this
    val onCompactCardChange = LocalOnCompactCardChange.current ?: return this
    val compactCard = LocalIllustDisplayConfig.current.compactCard
    val notificationHost = LocalNotificationHostState.current
    val compactMsg = stringResource(Res.string.illust_card_mode_compact)
    val fullMsg = stringResource(Res.string.illust_card_mode_full)
    val haptic = rememberHapticCue()
    val minSpanDeltaPx = with(LocalDensity.current) { PINCH_COMPACT_MIN_SPAN_DELTA_DP.dp.toPx() }
    val springSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val scope = rememberCoroutineScope()

    val settleAnim = remember { Animatable(1f) }
    var activePinchScale by remember { mutableFloatStateOf(Float.NaN) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    val latestCompact by rememberUpdatedState(compactCard)
    val latestOnChange by rememberUpdatedState(onCompactCardChange)
    val latestNotificationHost by rememberUpdatedState(notificationHost)
    val latestCompactMsg by rememberUpdatedState(compactMsg)
    val latestFullMsg by rememberUpdatedState(fullMsg)
    val latestMinSpanDeltaPx by rememberUpdatedState(minSpanDeltaPx)
    val latestSpringSpec by rememberUpdatedState(springSpec)

    fun settleVisualScale() {
        val from = activePinchScale
        if (from.isNaN()) return
        settleJob?.cancel()
        settleJob = scope.launch {
            settleAnim.snapTo(from)
            activePinchScale = Float.NaN
            settleAnim.animateTo(1f, latestSpringSpec)
        }
    }

    return this
        .clipToBounds()
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val tracker = PinchCompactGestureTracker()
                var didMultiTouch = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) {
                            if (didMultiTouch) {
                                event.changes.forEach { it.consume() }
                            }
                            break
                        }
                        if (pressedCount >= 2) {
                            didMultiTouch = true
                            val span = event.calculateCentroidSize(useCurrent = true) * 2f
                            val zoom = event.calculateZoom()
                            val step = tracker.onSample(
                                currentSpan = span,
                                zoomChange = zoom,
                                currentCompact = latestCompact,
                                minSpanDeltaPx = latestMinSpanDeltaPx,
                            )
                            val toggledTo = step.toggledTo
                            if (toggledTo != null) {
                                haptic(PixivHaptics.HapticCue.TOGGLE)
                                latestOnChange(toggledTo)
                                latestNotificationHost?.show(
                                    if (toggledTo) latestCompactMsg else latestFullMsg,
                                )
                                settleVisualScale()
                            } else if (!tracker.triggered && (step.visualScale != 1f || !activePinchScale.isNaN())) {
                                settleJob?.cancel()
                                activePinchScale = step.visualScale
                            }
                            event.changes.forEach { it.consume() }
                        } else if (didMultiTouch) {
                            event.changes.forEach { it.consume() }
                        }
                    }
                } finally {
                    settleVisualScale()
                }
            }
        }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                val scale = if (!activePinchScale.isNaN()) activePinchScale else settleAnim.value
                if (scale == 1f) {
                    placeable.placeRelative(0, 0)
                } else {
                    placeable.placeRelativeWithLayer(0, 0) {
                        scaleX = scale
                        scaleY = scale
                    }
                }
            }
        }
}
