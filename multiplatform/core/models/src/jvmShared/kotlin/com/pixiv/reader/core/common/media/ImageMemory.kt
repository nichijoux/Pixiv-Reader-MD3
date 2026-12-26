package com.pixiv.reader.core.common.media

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 位图按字节、帧清单按份数计费。相同键串行填充，失败和取消都不保留在途任务。 */
class ImageMemory<K : Any, V : Any>(
    slots: Int,
    private val limit: Long,
    private val generation: () -> Long = { 0L },
    private val weight: (V) -> Long = { 1L },
) {
    private val locks = Array(slots) { Mutex() }
    private val values = LinkedHashMap<K, V>(slots, .75f, true)
    private var revision = generation()
    private var used = 0L

    @Synchronized
    operator fun get(key: K): V? {
        val current = generation()
        if (revision != current) {
            revision = current
            values.clear()
            used = 0L
        }
        return values[key]
    }

    suspend fun load(
        key: K,
        active: () -> Unit,
        valid: (V) -> Boolean = { true },
        read: suspend (Long) -> V?,
    ): V? = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock {
        active()
        // 文件有效性检查可能访问磁盘，不持有整张表的锁。
        get(key)?.takeIf(valid)?.let { return@withLock it }
        val start = generation()
        val result = read(start) ?: return@withLock null
        val size = weight(result)
        synchronized(this) {
            active()
            if (start == revision && start == generation() && size in 1..limit) {
                values.remove(key)?.let { used -= weight(it) }
                while (used > limit - size && values.isNotEmpty()) {
                    val oldest = values.remove(values.keys.first()) ?: break
                    used -= weight(oldest)
                }
                values[key] = result
                used += size
            }
        }
        result
    }
}
