package com.pixiv.reader.core.common.format

import java.util.Locale

/**
 * locale-aware 计数紧凑格式化（zh 用万/亿，其余用 K/M/B，去尾零 ".0"）。
 * 纯函数，默认读 [Locale.getDefault]（由 MainActivity.attachBaseContext 随应用内语言同步设置）。
 */
fun formatCount(count: Long, locale: Locale = Locale.getDefault()): String {
    if (count < 0) return count.toString()
    for (u in compactUnits(locale)) {
        if (count >= u.threshold) {
            val value = count.toDouble() / u.threshold
            val text = String.format(locale, "%.1f", value)
            val symbols = java.text.DecimalFormatSymbols.getInstance(locale)
            val trimmed = text.removeSuffix("${symbols.decimalSeparator}${symbols.zeroDigit}")
            return "$trimmed${u.suffix}"
        }
    }
    return count.toString()
}

fun formatCountForNovel(count: Int, locale: Locale = Locale.getDefault()): String =
    formatCount(count.toLong(), locale)

private data class CompactUnit(val threshold: Long, val suffix: String)

private fun compactUnits(locale: Locale): List<CompactUnit> =
    if (locale.language.equals("zh", ignoreCase = true)) {
        listOf(CompactUnit(100_000_000L, "亿"), CompactUnit(10_000L, "万"))
    } else {
        listOf(
            CompactUnit(1_000_000_000L, "B"),
            CompactUnit(1_000_000L, "M"),
            CompactUnit(1_000L, "K")
        )
    }
