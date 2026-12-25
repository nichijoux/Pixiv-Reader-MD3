package com.pixiv.reader.core.ui.component.image

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf

data class ImagePageId(val work: Long, val index: Int, val source: String?)

// 缓存只属于当前看图会话。解码成功的页优先于迟到的网页尺寸，作品比例只用于占位。
@Stable
class PageMeasurements {
    private val ratios = mutableStateMapOf<ImagePageId, Float>()

    fun record(page: ImagePageId, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val ratio = width.toFloat() / height
        val previous = ratios[page]
        if (previous == null || kotlin.math.abs(previous - ratio) > .01f) ratios[page] = ratio
    }

    operator fun get(page: ImagePageId): Float? = ratios[page]

    fun ratio(page: ImagePageId, metadata: Float?, fallback: Float): Float =
        ratios[page] ?: metadata?.takeIf { it.isFinite() && it > 0f }
            ?: fallback.takeIf { it.isFinite() && it > 0f } ?: SEAMLESS_FALLBACK_ASPECT_RATIO

    fun stripRatio(page: ImagePageId, width: Int, height: Int, fallback: Float): Float =
        ratios[page]?.let(::safePageRatio) ?: resolvePageAspectRatio(width, height, fallback)
}
