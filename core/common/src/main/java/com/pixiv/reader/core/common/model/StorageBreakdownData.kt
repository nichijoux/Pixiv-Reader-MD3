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
) {
    /** 本地下载（已登记下载 + 仍在进行的受保护断点），与 [reclaimable] 互斥。 */
    val downloadBytes: Long get() = (downloads + checkpoints + orphaned - reclaimable).coerceAtLeast(0L)

    /** 数据库、自定义字体与其他应用私有数据。 */
    val appDataBytes: Long get() = databases + fonts + other

    val userDataTotal: Long get() = downloads + checkpoints + orphaned + databases + fonts + other

    val total: Long get() = userDataTotal + cache
}
