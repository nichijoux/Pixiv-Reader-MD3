package com.pixiv.reader.core.common.model

const val MAX_FILTERED_PAGE_FILLS = 3

/** 预组合相邻页不抢首载。成功空页也已加载，续页失败由页脚重试。 */
fun shouldLoadFeed(
    loaded: Boolean,
    busy: Boolean,
    selected: Boolean = true,
    refresh: Boolean = false,
    stale: Boolean = false,
    failedInitial: Boolean = false,
): Boolean = selected && !busy && (!loaded || refresh || stale || failedInitial)

/** 一次首载或续页的临时结果。请求完成后才合并键和游标，失败、取消及过期请求都不消耗它们。 */
class PageWindow<T, K : Any>(
    start: String? = null,
    private val visited: Set<String> = emptySet(),
    private val known: Set<K> = emptySet(),
    private val keyOf: ((T) -> K?)? = null,
    private val accepts: ((T) -> Boolean)? = null,
    private val rankOffset: Int? = null,
) {
    val items = mutableListOf<T>()
    val keys = mutableSetOf<K>()
    val consumed = mutableSetOf<String>()
    val ranks = mutableListOf<Int>()
    var rawCount = 0
        private set
    var cursor = start
        private set
    private var pages = 0

    /** 返回 true 表示本页无可见新增项，仍有预算继续请求。 */
    fun append(rows: List<T?>?, next: String?): Boolean {
        cursor?.let(consumed::add)
        // Gson 的空数组项仍占榜单位置，不能交给卡片或去重键读取。
        for (item in rows.orEmpty()) {
            rawCount++
            if (item == null || accepts != null && !accepts(item)) continue
            val key = keyOf?.invoke(item)
            if (key != null && (key in known || !keys.add(key))) continue
            items.add(item)
            if (rankOffset != null) ranks.add(rankOffset + rawCount)
        }
        cursor = next?.takeIf { it.isNotBlank() && it !in visited && it !in consumed }
        pages++
        return (accepts != null || rankOffset != null) && items.isEmpty() && cursor != null && pages <= MAX_FILTERED_PAGE_FILLS
    }
}

/** 本地库多读一条判断是否有下一页。游标按数据库原始行推进，解码失败不改变偏移。 */
data class ListWindow<T>(val entries: List<T>, val limit: Int, val hasMore: Boolean)

fun <T> List<T>.limitedWindow(limit: Int) = ListWindow(take(limit), limit, size > limit)
