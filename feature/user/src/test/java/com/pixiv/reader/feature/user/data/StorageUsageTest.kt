package com.pixiv.reader.feature.user.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageUsageTest {

    @Test
    fun fourCategoryBreakdownSumsToTotalWithoutDoubleCountingCheckpoints() {
        val usage = StorageUsage(
            downloads = 1024,
            checkpoints = 2048,
            orphaned = 4096,
            databases = 8192,
            fonts = 512,
            other = 1024,
            reclaimable = 5120,
            cache = 16384,
        )

        // 2048 断点中 1024 计入 reclaimable（4096 孤儿 + 1024 未保护断点），余下 1024 为进行中受保护断点
        assertEquals(2048L, usage.downloadBytes)
        assertEquals(5120L, usage.reclaimable)
        assertEquals(9728L, usage.appDataBytes)
        assertEquals(16896L, usage.userDataTotal)
        assertEquals(33280L, usage.total)
        assertEquals(usage.total, usage.cache + usage.downloadBytes + usage.reclaimable + usage.appDataBytes)
    }

    @Test
    fun cleaningReclaimableLeavesDownloadBytesUnchanged() {
        val before = StorageUsage(
            downloads = 1024,
            checkpoints = 2048,
            orphaned = 4096,
            databases = 8192,
            fonts = 0,
            other = 1024,
            reclaimable = 5120,
            cache = 4096,
        )
        val after = before.copy(orphaned = 0, checkpoints = 1024, reclaimable = 0)

        assertEquals(before.downloadBytes, after.downloadBytes)
        assertEquals(before.appDataBytes, after.appDataBytes)
        assertEquals(before.total - before.reclaimable, after.total)
    }
}
