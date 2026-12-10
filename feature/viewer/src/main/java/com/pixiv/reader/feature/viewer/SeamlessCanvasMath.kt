package com.pixiv.reader.feature.viewer

import com.pixiv.reader.core.network.model.IllustPageInfo

internal const val SEAMLESS_MIN_SCALE = 1f
internal const val SEAMLESS_MAX_SCALE = 4f
internal const val SEAMLESS_DOUBLE_TAP_SCALE = 2.5f
internal const val SEAMLESS_ZOOM_EPSILON = 0.01f
internal const val SEAMLESS_FALLBACK_ASPECT_RATIO = 0.75f
private const val MIN_SAFE_ASPECT_RATIO = 0.05f
private const val MAX_SAFE_ASPECT_RATIO = 10f
private const val MIN_FALLBACK_RATIO = 0.4f
private const val MAX_FALLBACK_RATIO = 2.0f

internal data class SeamlessCanvasTransform(
    val scale: Float = SEAMLESS_MIN_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val isZoomed: Boolean get() = scale > SEAMLESS_MIN_SCALE + SEAMLESS_ZOOM_EPSILON
}

internal data class PinchTransformStep(
    val scale: Float,
    val offsetX: Float,
    val verticalScreenDelta: Float,
)

internal data class DoubleTapZoomTarget(
    val scale: Float,
    val offsetX: Float,
    val verticalScreenDelta: Float,
)

internal data class VerticalPanResult(
    val offsetY: Float,
    val consumedScreenY: Float,
)

internal fun maxCanvasOffset(viewportExtent: Float, scale: Float): Float =
    ((viewportExtent * (scale - 1f)) / 2f).coerceAtLeast(0f)

internal fun clampCanvasOffset(offset: Float, viewportExtent: Float, scale: Float): Float {
    val max = maxCanvasOffset(viewportExtent, scale)
    return if (max <= 0f) 0f else offset.coerceIn(-max, max)
}

/** 未知尺寸页的兜底宽高比：优先复用首图比例（限幅 0.4..2.0），否则回退 3:4。 */
internal fun resolveFallbackAspectRatio(pages: List<IllustPageInfo>): Float {
    val first = pages.firstOrNull() ?: return SEAMLESS_FALLBACK_ASPECT_RATIO
    if (first.width <= 0 || first.height <= 0) return SEAMLESS_FALLBACK_ASPECT_RATIO
    val raw = first.width.toFloat() / first.height.toFloat()
    return raw.coerceIn(MIN_FALLBACK_RATIO, MAX_FALLBACK_RATIO)
}

/** 计算单页渲染宽高比，兜底防止极端或非法数值导致布局异常。 */
internal fun resolvePageAspectRatio(
    pageWidth: Int,
    pageHeight: Int,
    fallbackRatio: Float = SEAMLESS_FALLBACK_ASPECT_RATIO,
): Float {
    if (pageWidth > 0 && pageHeight > 0) {
        return (pageWidth.toFloat() / pageHeight.toFloat()).coerceIn(MIN_SAFE_ASPECT_RATIO, MAX_SAFE_ASPECT_RATIO)
    }
    return fallbackRatio.coerceIn(MIN_SAFE_ASPECT_RATIO, MAX_SAFE_ASPECT_RATIO)
}

/**
 * 计算单步双指缩放 + 平移后的新缩放值、横向偏移及需要施加的纵向屏幕位移。
 * 以视口中心为 TransformOrigin.Center，保持捏合中心点 (centroidX, centroidY) 紧贴双指。
 */
internal fun computePinchTransform(
    current: SeamlessCanvasTransform,
    zoomChange: Float,
    panX: Float,
    panY: Float,
    centroidX: Float,
    centroidY: Float,
    viewportW: Float,
    viewportH: Float,
    minScale: Float = SEAMLESS_MIN_SCALE,
    maxScale: Float = SEAMLESS_MAX_SCALE,
): PinchTransformStep {
    val safeScale = current.scale.coerceAtLeast(minScale)
    val newScale = (safeScale * zoomChange).coerceIn(minScale, maxScale)
    if (newScale <= minScale + 0.001f) {
        return PinchTransformStep(
            scale = minScale,
            offsetX = 0f,
            verticalScreenDelta = -current.offsetY,
        )
    }
    val actualZoom = newScale / safeScale
    val cx0 = viewportW / 2f
    val cy0 = viewportH / 2f
    val rawOffsetX = (centroidX - cx0) * (1f - actualZoom) + current.offsetX * actualZoom + panX
    val newOffsetX = clampCanvasOffset(rawOffsetX, viewportW, newScale)
    val idealOffsetY = (centroidY - cy0) * (1f - actualZoom) + current.offsetY * actualZoom + panY
    return PinchTransformStep(
        scale = newScale,
        offsetX = newOffsetX,
        verticalScreenDelta = idealOffsetY - current.offsetY,
    )
}

/**
 * 双击缩放目标：当前已放大则还原 1x；未放大则以点击处为焦点放大到 [zoomScale]。
 */
internal fun computeDoubleTapTarget(
    current: SeamlessCanvasTransform,
    tapX: Float,
    tapY: Float,
    viewportW: Float,
    viewportH: Float,
    zoomScale: Float = SEAMLESS_DOUBLE_TAP_SCALE,
): DoubleTapZoomTarget {
    if (current.isZoomed) {
        return DoubleTapZoomTarget(
            scale = SEAMLESS_MIN_SCALE,
            offsetX = 0f,
            verticalScreenDelta = -current.offsetY,
        )
    }
    val step = computePinchTransform(
        current = current,
        zoomChange = zoomScale / current.scale.coerceAtLeast(SEAMLESS_MIN_SCALE),
        panX = 0f,
        panY = 0f,
        centroidX = tapX,
        centroidY = tapY,
        viewportW = viewportW,
        viewportH = viewportH,
    )
    return DoubleTapZoomTarget(
        scale = step.scale,
        offsetX = step.offsetX,
        verticalScreenDelta = step.verticalScreenDelta,
    )
}

/**
 * 放大态纵向拖动三段式分发（Mihon/Webtoon 物理模型）：
 * 1. 若当前停留在首尾边缘溢出区（offsetY != 0）且反向拖回，先回收 offsetY 归零；
 * 2. 其余位移按 `-remaining / scale` 透传给 LazyColumn 跨页滚动（视觉 1:1 跟手）；
 * 3. 列表触顶/触底后仍剩余的位移吸收进 offsetY（上限 ±maxOffsetY），确保首尾页边角可见。
 */
internal fun splitVerticalPan(
    currentOffsetY: Float,
    dy: Float,
    scale: Float,
    maxOffsetY: Float,
    dispatchListScroll: (unscaledDelta: Float) -> Float,
): VerticalPanResult {
    if (scale <= SEAMLESS_MIN_SCALE + 0.0001f || maxOffsetY <= 0f) {
        if (dy != 0f) {
            val consumedUnscaled = dispatchListScroll(-dy)
            return VerticalPanResult(offsetY = 0f, consumedScreenY = -consumedUnscaled)
        }
        return VerticalPanResult(offsetY = 0f, consumedScreenY = 0f)
    }

    var offsetY = currentOffsetY
    var remaining = dy
    var consumedTotal = 0f

    if (offsetY > 0f && remaining < 0f) {
        val next = (offsetY + remaining).coerceAtLeast(0f)
        val used = next - offsetY
        offsetY = next
        remaining -= used
        consumedTotal += used
    } else if (offsetY < 0f && remaining > 0f) {
        val next = (offsetY + remaining).coerceAtMost(0f)
        val used = next - offsetY
        offsetY = next
        remaining -= used
        consumedTotal += used
    }

    if (remaining != 0f && offsetY == 0f) {
        val consumedUnscaled = dispatchListScroll(-remaining / scale)
        val consumedScreen = -consumedUnscaled * scale
        remaining -= consumedScreen
        consumedTotal += consumedScreen
    }

    if (remaining != 0f) {
        val next = (offsetY + remaining).coerceIn(-maxOffsetY, maxOffsetY)
        val used = next - offsetY
        offsetY = next
        consumedTotal += used
    }

    offsetY = offsetY.coerceIn(-maxOffsetY, maxOffsetY)
    return VerticalPanResult(offsetY = offsetY, consumedScreenY = consumedTotal)
}
