package com.pixiv.reader.feature.reader.state

internal fun <T : CharAnchored> List<T>.indexForChar(offset: Int): Int {
    if (offset < 0 || isEmpty() || last().endChar == 0) return 0
    // 分页器按正文顺序产生不重叠区间。跳过同一锚点的空页，字符间隙落在前一页。
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].endChar <= offset) low = mid + 1 else high = mid
    }
    return if (low < size && this[low].startChar <= offset) low else (low - 1).coerceAtLeast(0)
}

fun List<ReaderPage>.pageIndexForChar(charOffset: Int): Int = indexForChar(charOffset)

fun List<ReaderSpread>.spreadIndexForChar(charOffset: Int): Int = indexForChar(charOffset)

fun estimateOfficialPage(charOffset: Int, textLength: Int, officialPageCount: Int): Int {
    if (officialPageCount <= 0) return 1
    val ratio = charOffset.coerceIn(0, textLength).toFloat() / textLength.coerceAtLeast(1)
    return (ratio * officialPageCount).toInt().coerceIn(1, officialPageCount)
}

fun estimateCharFromOfficialPage(page: Int, textLength: Int, officialPageCount: Int): Int {
    if (textLength <= 0) return 0
    val count = officialPageCount.coerceAtLeast(1)
    val ratio = (page - 1).coerceAtLeast(0).toFloat() / count
    return (textLength * ratio).toInt().coerceIn(0, textLength)
}
