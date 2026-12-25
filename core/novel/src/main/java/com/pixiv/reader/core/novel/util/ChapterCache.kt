package com.pixiv.reader.core.novel.util

/** 宿主确定容量与有效期。检查和替换在同一把锁内，过期预读不能挤掉当前会话的正文。 */
class ChapterCache<T : Any>(private val limit: Int) {
    private class Entry<T>(val value: T, val current: () -> Boolean)
    private val items = LinkedHashMap<Long, Entry<T>>(limit, .75f, true)

    @Synchronized
    operator fun get(id: Long): T? {
        val entry = items[id] ?: return null
        if (entry.current()) return entry.value
        items.remove(id)
        return null
    }

    @Synchronized
    fun put(id: Long, value: T, current: () -> Boolean = { true }) {
        if (!current()) return
        items[id] = Entry(value, current)
        if (items.size > limit) items.remove(items.keys.first())
    }
}
