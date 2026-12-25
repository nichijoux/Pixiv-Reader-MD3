package com.pixiv.reader.core.common.media

// 页号从 1 开始。缺页后只移动查看器下标，不能重排原文件或修改持久化范围。
class LocalImagePages(val numbers: List<Int>, declaredCount: Int, val single: Boolean) {
    val total = maxOf(declaredCount, numbers.lastOrNull() ?: 0)
    val missing get() = numbers.isEmpty()
    val partial get() = !single && numbers.size in 1 until total

    fun restore(number: Int): Int {
        if (missing || single) return 0
        val index = numbers.binarySearch(number)
        return if (index >= 0) index else (-index - 1).coerceAtMost(numbers.lastIndex)
    }

    fun number(index: Int): Int? = numbers.getOrNull(index)
    fun slot(index: Int): Int? = number(index)?.let { if (single) 0 else it - 1 }
}
