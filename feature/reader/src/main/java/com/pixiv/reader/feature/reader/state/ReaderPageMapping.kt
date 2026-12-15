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
    if (textLength <= 0 || officialPageCount <= 1) return 1
    val index = charOffset.coerceIn(0, textLength).toLong() * officialPageCount / textLength
    return index.coerceAtMost(officialPageCount - 1L).toInt() + 1
}

fun estimateCharFromOfficialPage(page: Int, textLength: Int, officialPageCount: Int): Int {
    if (textLength <= 0 || officialPageCount <= 1) return 0
    val index = page.coerceIn(1, officialPageCount) - 1L
    // 页首向上取整，避免非整除的页首落入前一页。
    return ((index * textLength + officialPageCount - 1) / officialPageCount).toInt()
}
