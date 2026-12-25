package com.pixiv.reader.core.common.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class StorageReviewTest {
    private val usage = StorageUsage.measured(
        downloads = 50, databases = 12, fonts = 8, other = 3,
        cacheBytes = 100, expiredCache = 30, checkpoints = 25, unusedCheckpoints = 5, orphaned = 10,
    )

    @Test fun sharedTotalsKeepActiveCheckpointsSeparateAndCountExpiredBytesOnce() {
        assertEquals(70L, usage.downloadBytes)
        assertEquals(23L, usage.appDataBytes)
        assertEquals(70L, usage.cache)
        assertEquals(100L, usage.cacheBytes)
        assertEquals(45L, usage.reclaimable)
        assertEquals(208L, usage.total)
        assertEquals(usage.total, usage.cache + usage.downloadBytes + usage.reclaimable + usage.appDataBytes)
        val limited = StorageUsage.measured(15, 0, 0, 9, checkpoints = 2, unusedCheckpoints = 5, expiredCache = 90)
        assertEquals(15L, limited.downloadBytes)
        assertEquals(11L, limited.reclaimable)
    }

    @Test fun aConfirmationOnlyAppliesOnceAndNeverToAReplacementOfTheSameSize() {
        val review = StorageReview<String>()
        val first = review.record(usage, "first")
        val second = review.record(usage, "next")
        assertNotEquals(first, second)
        assertNull(review.take(first))
        assertNull(review.take(second.copy()))
        assertEquals("next", review.take(second))
        assertNull(review.take(second))
        val third = review.record(usage, "third")
        review.invalidate()
        assertNull(review.take(third))
        assertNull(review.take(review.record(StorageUsage.measured(1, 2, 3, 4), "empty")))
    }
}
