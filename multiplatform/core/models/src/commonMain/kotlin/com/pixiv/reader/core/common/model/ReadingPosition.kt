package com.pixiv.reader.core.common.model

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
