package com.pixiv.reader.feature.reader.data

object NovelTextSearch {
    const val MAX_RESULTS = 500

    fun search(fullText: String, query: String, checkActive: () -> Unit = {}): List<Int> {
        if (query.length > fullText.length || query.isBlank()) return emptyList()
        // 长串重复前缀会让逐位置比较退化为平方级。整篇精确匹配无需分配前缀表。
        if (query.length >= 32 && query.length < fullText.length &&
            !query.first().isLowSurrogate() && !query.last().isHighSurrogate()
        ) {
            return searchLong(fullText, query, checkActive)
        }
        val first = query.first()
        if (query.length in 2..31 && first in '\u4e00'..'\u9fff' && query[1] in '\u4e00'..'\u9fff') {
            return searchHanPrefix(fullText, query, checkActive)
        }
        val tail = query.last()
        val results = mutableListOf<Int>()
        val batchSize = (131_072 / query.length).coerceIn(1, 4096)
        val last = fullText.length - query.length
        var from = 0
        // 仅分段限制起点，跨段匹配仍在原文上完成，长文无命中也能取消。
        while (from <= last) {
            checkActive()
            val end = from + minOf(batchSize - 1, last - from)
            while (from <= end) {
                if (fullText[from].canMatch(first) && fullText[from + query.lastIndex].canMatch(tail) &&
                    fullText.matchesWord(from, query, 0)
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

    // 词首两个汉字不需大小写折叠。第二个字不能作词首时可以跨过两个字，剩余部分仍按忽略大小写匹配。
    private fun searchHanPrefix(text: String, query: String, checkActive: () -> Unit): List<Int> {
        val first = query[0]
        val second = query[1]
        val results = mutableListOf<Int>()
        var from = 0
        val last = text.length - query.length
        while (from <= last) {
            checkActive()
            val end = from + minOf(4095, last - from)
            while (from <= end) {
                val next = text[from + 1]
                if (next == second && text[from] == first &&
                    (query.length == 2 || text.matchesWord(from, query, 2))
                ) {
                    results.add(from)
                    if (results.size == MAX_RESULTS) return results
                    from += query.length
                } else from += if (next == first) 1 else 2
            }
        }
        return results
    }

    private fun searchLong(text: String, query: String, checkActive: () -> Unit): List<Int> {
        val prefix = IntArray(query.length)
        fun advance(matched: Int, source: String, index: Int): Int {
            var length = matched
            while (true) {
                if (source.matchesUnit(index, query, length)) return length + 1
                if (length == 0) return 0
                length = prefix[length - 1]
            }
        }
        for (i in 1 until query.length) {
            if (i % 4096 == 0) checkActive()
            prefix[i] = advance(prefix[i - 1], query, i)
        }
        val results = mutableListOf<Int>()
        var matched = 0
        for (i in text.indices) {
            if (i % 4096 == 0) checkActive()
            matched = advance(matched, text, i)
            if (matched == query.length) {
                results.add(i + 1 - matched)
                if (results.size == MAX_RESULTS) break
                matched = 0
            }
        }
        return results
    }

    private fun String.matchesWord(from: Int, query: String, start: Int): Boolean {
        for (i in start until query.length) {
            if (!matchesUnit(from + i, query, i)) return false
        }
        return true
    }

    // 相同的孤立代理项仍可字面匹配。只有两边都是完整字符时才比较补充平面的大小写。
    private fun String.matchesUnit(index: Int, query: String, i: Int): Boolean {
        val expected = query[i]
        val actual = this[index]
        if (actual == expected) return true
        if (!expected.isSurrogate()) return actual.canMatch(expected)
        val back = if (expected.isLowSurrogate()) 1 else 0
        return hasPairAt(index - back) && query.hasPairAt(i - back) &&
            regionMatches(index - back, query, i - back, 2, ignoreCase = true)
    }

    private fun String.hasPairAt(index: Int): Boolean =
        index in 0 until lastIndex && this[index].isHighSurrogate() && this[index + 1].isLowSurrogate()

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
