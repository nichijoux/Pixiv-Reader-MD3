package com.pixiv.reader.core.novel.util

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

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

    // 网络与解析在锁外进行。取消后即使底层读取正常返回，也不能淘汰当前章节。
    suspend fun load(
        id: Long,
        valid: (T) -> Boolean,
        cacheable: (T) -> Boolean = { true },
        read: suspend (Long) -> T?,
    ): T? {
        this[id]?.let { return it }
        val value = read(id) ?: return null
        currentCoroutineContext().ensureActive()
        check(valid(value))
        if (cacheable(value)) put(id, value) { valid(value) }
        return value
    }

    @Synchronized
    fun put(id: Long, value: T, current: () -> Boolean = { true }) {
        if (!current()) return
        items[id] = Entry(value, current)
        if (items.size > limit) items.remove(items.keys.first())
    }
}
