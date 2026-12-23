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
