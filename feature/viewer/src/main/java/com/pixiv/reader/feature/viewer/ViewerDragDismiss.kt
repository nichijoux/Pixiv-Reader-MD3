package com.pixiv.reader.feature.viewer

import kotlin.math.roundToInt

internal fun computeDismissProgress(offsetY: Float, thresholdPx: Float): Float {
    if (thresholdPx <= 0f || offsetY <= 0f) return 0f
    return (offsetY / thresholdPx).coerceIn(0f, 1f)
}

internal fun computeDismissScale(progress: Float): Float {
    val clamped = progress.coerceIn(0f, 1f)
    return 1f - 0.16f * clamped
}

internal fun computeDismissScrimAlpha(progress: Float): Float {
    val clamped = progress.coerceIn(0f, 1f)
    return (1f - 0.65f * clamped).coerceIn(0.25f, 1f)
}

internal fun shouldDismissOnRelease(
    offsetY: Float,
    velocityY: Float,
    thresholdPx: Float,
    velocityThresholdPx: Float,
): Boolean {
    if (offsetY <= 0f) return false
    if (thresholdPx > 0f && offsetY >= thresholdPx) return true
    return velocityThresholdPx > 0f && velocityY >= velocityThresholdPx && offsetY >= thresholdPx * 0.25f
}

internal fun scrubberPageIndex(fraction: Float, pageCount: Int): Int {
    if (pageCount <= 1) return 0
    val maxIndex = pageCount - 1
    return (fraction.coerceIn(0f, 1f) * maxIndex).roundToInt().coerceIn(0, maxIndex)
}
