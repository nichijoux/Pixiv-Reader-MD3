package com.pixiv.reader.core.ui.component.image

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 漫画级统一缩放竖向无缝画布（作品无缝查看器与 pixiv COMIC 阅读器共用）：
 * - 1x 态单指纵滑零干预，保留 LazyColumn 原生滚动与惯性；
 * - 随时支持双指焦点击准缩放与双击平滑缩放（1x ↔ 2.5x）；
 * - 放大态支持横向平移、跨页 1:1 连续滚动、首尾页边缘溢出覆盖与二维惯性 Fling；
 * - 单击透传给 [onToggleChrome]，同时保留子项可点击控件（如失败重试/下一话按钮）的优先响应。
 */
@Composable
fun ZoomableVerticalCanvas(
    contentKey: Any?,
    state: LazyListState,
    onToggleChrome: () -> Unit,
    modifier: Modifier = Modifier,
    onZoomChanged: ((Boolean) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    // 换作品时终止旧的缩放与惯性滚动，避免继续推动复用的列表。
    val scope = key(contentKey, state) { rememberCoroutineScope() }
    val decaySpec = rememberSplineBasedDecay<Float>()

    var transform by remember(contentKey, state) { mutableStateOf(SeamlessCanvasTransform()) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var activeAnimJob by remember(contentKey, state) { mutableStateOf<Job?>(null) }

    val latestToggleChrome by rememberUpdatedState(onToggleChrome)
    val latestZoomChanged by rememberUpdatedState(onZoomChanged)
    val latestLongClick by rememberUpdatedState(onLongClick)
    val zoomed by remember(contentKey, state) { derivedStateOf { transform.isZoomed } }
    LaunchedEffect(contentKey, state, zoomed) {
        latestZoomChanged?.invoke(zoomed)
    }

    fun applyVerticalPan(dy: Float, targetScale: Float): Float {
        val maxY = maxCanvasOffset(viewportSize.height.toFloat(), targetScale)
        val result = splitVerticalPan(
            currentOffsetY = transform.offsetY,
            dy = dy,
            scale = targetScale,
            maxOffsetY = maxY,
            dispatchListScroll = { unscaled -> state.dispatchRawDelta(unscaled) },
        )
        transform = transform.copy(offsetY = result.offsetY)
        return result.consumedScreenY
    }

    fun animateDoubleTap(tapOffset: Offset) {
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        if (vw <= 0f || vh <= 0f) return
        val start = transform
        val target = computeDoubleTapTarget(
            current = start,
            tapX = tapOffset.x,
            tapY = tapOffset.y,
            viewportW = vw,
            viewportH = vh,
        )
        activeAnimJob?.cancel()
        activeAnimJob = scope.launch {
            var prevProgress = 0f
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            ) { progress, _ ->
                val stepProgress = progress - prevProgress
                prevProgress = progress
                val curScale = start.scale + (target.scale - start.scale) * progress
                val curOffsetX = start.offsetX + (target.offsetX - start.offsetX) * progress
                transform = transform.copy(
                    scale = curScale,
                    offsetX = clampCanvasOffset(curOffsetX, vw, curScale),
                )
                applyVerticalPan(target.verticalScreenDelta * stepProgress, curScale)
            }
            if (target.scale <= SEAMLESS_MIN_SCALE + 0.001f) {
                transform = SeamlessCanvasTransform()
            }
        }
    }

    fun launchZoomedFling(vx: Float, vy: Float) {
        if (!transform.isZoomed) return
        val vw = viewportSize.width.toFloat()
        if (vw <= 0f) return
        activeAnimJob?.cancel()
        activeAnimJob = scope.launch {
            if (abs(vx) > 50f) {
                launch {
                    var lastValue = 0f
                    AnimationState(initialValue = 0f, initialVelocity = vx).animateDecay(decaySpec) {
                        val delta = value - lastValue
                        lastValue = value
                        val scale = transform.scale
                        val nextX = clampCanvasOffset(transform.offsetX + delta, vw, scale)
                        val moved = abs(nextX - transform.offsetX)
                        transform = transform.copy(offsetX = nextX)
                        if (moved < 0.01f) cancelAnimation()
                    }
                }
            }
            if (abs(vy) > 50f) {
                launch {
                    var lastValue = 0f
                    AnimationState(initialValue = 0f, initialVelocity = vy).animateDecay(decaySpec) {
                        val delta = value - lastValue
                        lastValue = value
                        val consumed = applyVerticalPan(delta, transform.scale)
                        if (abs(consumed) < 0.01f) cancelAnimation()
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .pointerInput(contentKey, state) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    activeAnimJob?.cancel()
                    val velocityTracker = VelocityTracker()
                    var totalPanDistance = 0f
                    var didZoomedPan = false
                    var didPinch = false

                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressedChanges = event.changes.filter { it.pressed }
                        val pressedCount = pressedChanges.size
                        if (pressedCount == 0) {
                            if (didPinch || didZoomedPan) {
                                event.changes.forEach { it.consume() }
                            }
                            break
                        }

                        if (pressedCount >= 2) {
                            didPinch = true
                            val vw = viewportSize.width.toFloat()
                            val vh = viewportSize.height.toFloat()
                            if (vw > 0f && vh > 0f) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid != Offset.Unspecified) {
                                    val step = computePinchTransform(
                                        current = transform,
                                        zoomChange = zoom,
                                        panX = pan.x,
                                        panY = pan.y,
                                        centroidX = centroid.x,
                                        centroidY = centroid.y,
                                        viewportW = vw,
                                        viewportH = vh,
                                    )
                                    transform = transform.copy(
                                        scale = step.scale,
                                        offsetX = step.offsetX,
                                    )
                                    applyVerticalPan(step.verticalScreenDelta, step.scale)
                                }
                            }
                            event.changes.forEach { it.consume() }
                        } else if (transform.isZoomed) {
                            val change = pressedChanges.first()
                            val delta = change.position - change.previousPosition
                            if (didPinch) {
                                didPinch = false
                                velocityTracker.resetTracking()
                                change.consume()
                            } else {
                                totalPanDistance += delta.getDistance()
                                if (didZoomedPan || totalPanDistance > touchSlop) {
                                    didZoomedPan = true
                                    val vw = viewportSize.width.toFloat()
                                    val scale = transform.scale
                                    transform = transform.copy(
                                        offsetX = clampCanvasOffset(transform.offsetX + delta.x, vw, scale),
                                    )
                                    applyVerticalPan(delta.y, scale)
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    change.consume()
                                }
                            }
                        } else if (didPinch) {
                            event.changes.forEach { it.consume() }
                        }
                    }

                    if (didZoomedPan && !didPinch && transform.isZoomed) {
                        val velocity = velocityTracker.calculateVelocity()
                        launchZoomedFling(velocity.x, velocity.y)
                    }
                }
            }
            .pointerInput(contentKey, state, onLongClick != null) {
                detectTapGestures(
                    onTap = { latestToggleChrome() },
                    onDoubleTap = { tapOffset -> animateDoubleTap(tapOffset) },
                    onLongPress = if (latestLongClick != null) ({ latestLongClick?.invoke() }) else null,
                )
            },
    ) {
        LazyColumn(
            state = state,
            userScrollEnabled = !zoomed,
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin.Center
                    scaleX = transform.scale
                    scaleY = transform.scale
                    translationX = transform.offsetX
                    translationY = transform.offsetY
                },
            content = content,
        )
    }
}
