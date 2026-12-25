package com.pixiv.reader.core.common.config

object ReaderTypography {
    const val SIZE = 17
    const val WEIGHT = 400
    const val INDENT = 2
    const val FAMILY = "serif"
    const val LINE = .45f
    const val LETTER = 0f
    const val PARAGRAPH = .6f
    val sizes = 14..24
    val families = listOf(FAMILY, "sans", "mono", "custom")

    // Android 旧偏好直接存行高倍数；桌面原字段一直是增量。转换只作用于显示值。
    fun lineSpacing(raw: Float, legacyMultiplier: Boolean = false): Float {
        if (!raw.isFinite()) return LINE
        val delta = if (legacyMultiplier && raw > 1f) raw - 1.6f else raw
        return delta.coerceIn(-1f, 1f)
    }

    fun family(raw: String?, customAvailable: Boolean) =
        raw?.takeIf { it in families && (it != "custom" || customAvailable) } ?: FAMILY

    fun paragraphSpacing(raw: Float) = if (raw.isFinite()) raw.coerceIn(0f, 2f) else PARAGRAPH
    fun letterSpacing(raw: Float) = if (raw.isFinite()) raw.coerceIn(-.5f, .5f) else LETTER
    fun brightness(raw: Float) = if (raw.isFinite()) raw.coerceIn(.05f, 1f) else 1f
    fun manualBrightness(raw: Float) = if (raw.isFinite()) raw.coerceIn(.05f, .99f) else .7f
}
