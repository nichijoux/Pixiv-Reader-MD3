package com.pixiv.reader.feature.reader.data

object NovelTextSearch {
    const val MAX_RESULTS = 500

    fun search(fullText: String, query: String, checkActive: () -> Unit = {}): List<Int> {
        if (query.isBlank() || query.length > fullText.length) return emptyList()
        val results = mutableListOf<Int>()
        val first = query.first()
        val tail = query.last()
        val batchSize = (131_072 / query.length).coerceIn(1, 4096)
        val last = fullText.length - query.length
        var from = 0
        // 仅分段限制起点，跨段匹配仍在原文上完成，长文无命中也能取消。
        while (from <= last) {
            checkActive()
            val end = from + minOf(batchSize - 1, last - from)
            while (from <= end) {
                if (fullText[from].canMatch(first) && fullText[from + query.lastIndex].canMatch(tail) &&
                    fullText.regionMatches(from, query, 0, query.length, ignoreCase = true)
                ) {
                    results.add(from)
                    if (results.size == MAX_RESULTS) return results
                    from += query.length
                } else {
                    from++
                }
            }
        }
        return results
    }

    // 首尾先排除明显不匹配的候选。跨字符集大小写和代理对仍交给完整的 regionMatches。
    private fun Char.canMatch(expected: Char): Boolean {
        if (this == expected) return true
        if (expected in '\u4e00'..'\u9fff') return false
        if (code < 128 && expected.code < 128) {
            val lower = expected.code or 32
            return lower in 'a'.code..'z'.code && (code or 32) == lower
        }
        return expected.isSurrogate() || equals(expected, ignoreCase = true)
    }
}
