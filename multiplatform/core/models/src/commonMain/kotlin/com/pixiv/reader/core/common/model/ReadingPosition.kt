package com.pixiv.reader.core.common.model

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class ReadingSource {
    ONLINE, LOCAL, IMAGE;

    companion object {
        fun from(key: String) = when {
            key.isEmpty() -> ONLINE
            key.startsWith("image:") -> IMAGE
            else -> LOCAL
        }
    }
}

// 调用方先按账号和已确认的本机文件选出候选。位置允许后退，时间相同时由原表顺序决定。
data class ReadingCandidate<T>(val value: T, val offset: Int, val stamp: Long, val order: Long = 0) {
    fun validSince(since: Long) = offset >= 0 && stamp >= since
}

fun <T> Iterable<ReadingCandidate<T>>.latestReading(since: Long = Long.MIN_VALUE): T? {
    var latest: ReadingCandidate<T>? = null
    for (item in this) {
        if (!item.validSince(since)) continue
        val old = latest
        if (old == null || item.stamp > old.stamp || item.stamp == old.stamp && item.order > old.order) {
            latest = item
        }
    }
    return latest?.value
}

const val READING_BATCH = 32

// 按原始行数继续读取，避免失效文件或同一路径的旧键提前占满 20 个可见位置。
suspend fun <R, T : Any> recentReadings(
    fetch: suspend (offset: Int) -> List<R>,
    resolve: suspend (R) -> T?,
    key: (T) -> Pair<Long, String>,
): List<T> {
    val result = linkedMapOf<Pair<Long, String>, T>()
    var offset = 0
    do {
        currentCoroutineContext().ensureActive()
        val rows = fetch(offset)
        for (row in rows) {
            currentCoroutineContext().ensureActive()
            val item = resolve(row) ?: continue
            result.getOrPut(key(item)) { item }
            if (result.size == 20) return result.values.toList()
        }
        offset += rows.size
    } while (rows.size == READING_BATCH)
    return result.values.toList()
}
