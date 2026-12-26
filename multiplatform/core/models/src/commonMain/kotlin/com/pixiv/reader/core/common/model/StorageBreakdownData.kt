package com.pixiv.reader.core.common.model

data class StorageUsage(
    val downloads: Long,
    val checkpoints: Long,
    val orphaned: Long,
    val databases: Long,
    val fonts: Long,
    val other: Long,
    val reclaimable: Long,
    val cache: Long = 0L,
    val expiredCache: Long = 0L,
    private val scan: Long = 0L,
) {
    /** 本地下载（已登记下载 + 仍在进行的受保护断点），与 [reclaimable] 互斥。 */
    val downloadBytes: Long get() = downloads + (checkpoints + orphaned - (reclaimable - expiredCache)).coerceAtLeast(0L)

    // 过期预览也会在清空全部缓存时移除，但在占用图中只计入可清理一栏。
    val cacheBytes: Long get() = cache + expiredCache

    /** 数据库、自定义字体与其他应用私有数据。 */
    val appDataBytes: Long get() = databases + fonts + other

    val userDataTotal: Long get() = downloads + checkpoints + orphaned + databases + fonts + other

    val total: Long get() = userDataTotal + cacheBytes

    companion object {
        fun measured(
            downloads: Long, databases: Long, fonts: Long, cacheBytes: Long,
            other: Long = 0L, checkpoints: Long = 0L, unusedCheckpoints: Long = 0L,
            orphaned: Long = 0L, expiredCache: Long = 0L,
        ): StorageUsage {
            val expired = expiredCache.coerceIn(0L, cacheBytes)
            val unused = unusedCheckpoints.coerceIn(0L, checkpoints)
            return StorageUsage(
                downloads, checkpoints, orphaned, databases, fonts, other,
                reclaimable = orphaned + unused + expired,
                cache = cacheBytes - expired, expiredCache = expired,
            )
        }
    }
}

// 文件发生替换后总字节数可能相等。给每轮确认单独的标识，避免 StateFlow 合并相同的统计值。
class StorageReview<T : Any> {
    private var sequence = 0L
    private var latest: Pair<StorageUsage, T>? = null

    fun record(usage: StorageUsage, candidates: T): StorageUsage {
        val result = usage.copy(scan = ++sequence)
        latest = if (result.reclaimable > 0L) result to candidates else null
        return result
    }

    fun invalidate() {
        latest = null
    }

    fun take(confirmed: StorageUsage): T? {
        val (snapshot, candidates) = latest ?: return null
        if (snapshot !== confirmed) return null
        latest = null
        return candidates
    }
}

interface StorageStore {
    suspend fun previewBytes(): Long
    suspend fun storageUsage(): StorageUsage
    suspend fun clearCache()
    suspend fun cleanUnused(confirmed: StorageUsage): Long
}
