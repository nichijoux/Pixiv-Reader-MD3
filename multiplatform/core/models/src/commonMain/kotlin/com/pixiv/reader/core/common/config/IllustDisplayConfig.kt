package com.pixiv.reader.core.common.config

/** 瀑布流与插画展示配置（列数 0 表示跟随宽度自适应）。 */
data class IllustDisplayConfig(
    val portraitColumns: Int = 0,
    val landscapeColumns: Int = 0,
    val compactCard: Boolean = false,
    val thumbQuality: ThumbImageQuality = ThumbImageQuality.MEDIUM,
    val detailQuality: DetailImageQuality = DetailImageQuality.LARGE,
    val isUnmeteredNetwork: Boolean = false,
    val doubleTapBookmark: Boolean = true,
) {
    fun resolvedColumns(isLandscape: Boolean): Int? {
        val count = if (isLandscape) landscapeColumns else portraitColumns
        return count.takeIf { it in 2..6 }
    }

    fun shouldUseOriginalDetail(): Boolean = when (detailQuality) {
        DetailImageQuality.LARGE -> false
        DetailImageQuality.ORIGINAL -> true
        DetailImageQuality.ORIGINAL_WIFI -> isUnmeteredNetwork
    }
}

// 旧快照可能只有一边的尺寸，不能与另一来源的单边拼接。
fun coverAspectRatio(width: Int, height: Int): Float? =
    if (width > 0 && height > 0) width.toFloat() / height else null

fun detailImage(preview: String?, original: String?, preferOriginal: Boolean): String? {
    val display = preview?.takeIf(String::isNotBlank)
    val full = original?.takeIf(String::isNotBlank)
    return if (preferOriginal) full ?: display else display ?: full
}

fun ThumbImageQuality.chooseCover(medium: String?, large: String?): String? {
    val primary = if (this == ThumbImageQuality.LARGE) large else medium
    val fallback = if (this == ThumbImageQuality.LARGE) medium else large
    return primary?.takeIf(String::isNotBlank) ?: fallback?.takeIf(String::isNotBlank)
}
