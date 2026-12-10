package com.pixiv.reader.feature.viewer

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.core.ui.theme.Spacing
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 漫画级真无缝竖向查看器（Webtoon 画布模式）：
 * - 单图作品走居中 Fit 全屏 [ZoomableImage]；
 * - 多图作品按每 P 真实宽高比 0 缝隙按宽铺满（解码后自动回填真实尺寸，消除不同分辨率混排的黑边），
 *   并将双指缩放、双击放大与放大态平移/惯性滚动提升至整条 [LazyColumn] 外层，支持放大后跨页顺滑连续滚动。
 */
@Composable
internal fun SeamlessWebtoonViewer(
    illustKey: Long,
    pages: List<IllustPageInfo>,
    isOriginal: Boolean,
    state: LazyListState,
    onPageSizeResolved: (index: Int, width: Int, height: Int) -> Unit,
    onToggleBars: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pages.size == 1) {
        val page = pages.first()
        ZoomableImage(
            model = if (isOriginal) page.originalUrl ?: page.displayUrl else page.displayUrl,
            contentDescription = null,
            modifier = modifier.fillMaxSize(),
            onClick = onToggleBars,
        )
        return
    }

    val scope = rememberCoroutineScope()
    val decaySpec = rememberSplineBasedDecay<Float>()
    val fallbackRatio = remember(pages) { resolveFallbackAspectRatio(pages) }

    var transform by remember(illustKey) { mutableStateOf(SeamlessCanvasTransform()) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var activeAnimJob by remember(illustKey) { mutableStateOf<Job?>(null) }

    val latestToggleBars by rememberUpdatedState(onToggleBars)
    val latestOnSizeResolved by rememberUpdatedState(onPageSizeResolved)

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
            // Initial 通道仅在双指捏合或放大态拖过 touchSlop 时消费事件：
            // 1x 态单指纵滑零干预，完全交由 LazyColumn 原生滚动与惯性；
            // 单击/双击不在此消费，留给下方 Main 通道（同时保留失败页重试按钮优先响应）。
            .pointerInput(illustKey) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val firstDown = awaitFirstDown(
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
                            // 始终消费双指事件，防止底层 LazyColumn 或单击手势误触发
                            event.changes.forEach { it.consume() }
                        } else if (transform.isZoomed) {
                            val change = pressedChanges.first()
                            val delta = change.position - change.previousPosition
                            if (didPinch) {
                                // 双指抬起剩一指时重置起点，避免切回单指瞬间位置跳变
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
                            // 刚从放大态捏合缩回 1x，抬手前继续吞掉残余事件避免触发单击切栏
                            event.changes.forEach { it.consume() }
                        }
                    }

                    if (didZoomedPan && !didPinch && transform.isZoomed) {
                        val velocity = velocityTracker.calculateVelocity()
                        launchZoomedFling(velocity.x, velocity.y)
                    }
                }
            }
            .pointerInput(illustKey) {
                detectTapGestures(
                    onTap = { latestToggleBars() },
                    onDoubleTap = { tapOffset -> animateDoubleTap(tapOffset) },
                )
            },
    ) {
        LazyColumn(
            state = state,
            userScrollEnabled = !transform.isZoomed,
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
        ) {
            itemsIndexed(
                items = pages,
                key = { index, _ -> index },
            ) { index, page ->
                val ratio = resolvePageAspectRatio(page.width, page.height, fallbackRatio)
                val model = if (isOriginal) page.originalUrl ?: page.displayUrl else page.displayUrl
                SeamlessPageItem(
                    index = index,
                    model = model,
                    aspectRatio = ratio,
                    onSizeResolved = { w, h -> latestOnSizeResolved(index, w, h) },
                )
            }
        }
    }
}

private const val MAX_EXTREME_STRIP_DECODE_HEIGHT = 4096
private const val EXTREME_STRIP_RATIO_THRESHOLD = 0.28f

@Composable
private fun SeamlessPageItem(
    index: Int,
    model: String?,
    aspectRatio: Float,
    onSizeResolved: (width: Int, height: Int) -> Unit,
) {
    var retryNonce by remember(model) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val isExtremeStrip = aspectRatio < EXTREME_STRIP_RATIO_THRESHOLD
    val request = remember(model, retryNonce, isExtremeStrip, context) {
        ImageRequest.Builder(context)
            .data(model)
            .setParameter("retry_nonce", retryNonce, memoryCacheKey = null)
            .apply {
                // 超长条漫（高宽比 > 3.5）限制解码高度防低端机 GPU 纹理上限崩溃
                if (isExtremeStrip) {
                    size(Size(Dimension.Undefined, Dimension(MAX_EXTREME_STRIP_DECODE_HEIGHT)))
                }
            }
            .build()
    }

    SubcomposeAsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        onSuccess = { result ->
            val drawable = result.result.drawable
            val w = drawable.intrinsicWidth
            val h = drawable.intrinsicHeight
            if (w > 0 && h > 0) {
                onSizeResolved(w, h)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio),
        loading = {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = Color.White.copy(alpha = 0.7f),
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.5f),
                    )
                }
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { retryNonce++ },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.padding(Spacing.lg),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(CoreUiR.string.retry),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(CoreUiR.string.detail_load_retry),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        },
        success = {
            SubcomposeAsyncImageContent(
                modifier = Modifier.fillMaxSize(),
            )
        },
    )
}
