package com.pixiv.reader.core.download

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TransferPlanTest {
    @Test fun restartReuseAndIncompleteRanges() {
        assertEquals(TransferPlan.Reuse, transferPlan(416, 3, "bytes */3", 0))
        for (header in listOf(null, "bytes */0", "items */3", "bytes 1-2/3", "bytes */9", "bytes */+3", "bytes */*")) {
            assertEquals(TransferPlan.Restart, transferPlan(416, 3, header, 0))
        }
        for (header in listOf("bytes 3-2/6", "bytes 2-5/6", "bytes 3-5/*", "bytes 3-6/6",
            "bytes 3-5/9223372036854775808", "bytes 3-5/6 junk", null)) {
            assertEquals(TransferPlan.Restart, transferPlan(206, 3, header, 3))
        }
        val fresh = assertIs<TransferPlan.Body>(transferPlan(200, 3, null, -1))
        assertEquals(0L, fresh.start)
        assertFalse(fresh.partial)
        assertFalse(fresh.complete(0))
        assertTrue(fresh.complete(9))
        val slice = assertIs<TransferPlan.Body>(transferPlan(206, 3, "bytes 3-4/6", 2))
        assertFalse(slice.finalSegment)
        assertFalse(slice.complete(2))
        val tail = assertIs<TransferPlan.Body>(transferPlan(206, 3, "BYTES 3-5/6", -1))
        assertEquals(3L, tail.start)
        assertTrue(tail.fits(2, 1))
        assertFalse(tail.fits(2, Long.MAX_VALUE))
        assertTrue(tail.complete(3))
        assertFalse(tail.complete(2))
        assertFalse(tail.complete(4))
        assertIs<TransferPlan.Reject>(transferPlan(206, 3, "bytes 3-5/6", 4))
        assertEquals(TransferFailure.PERMANENT, transferFailure(403))
        assertEquals(TransferFailure.TEMPORARY, transferFailure(403, image = false))
        assertEquals(TransferFailure.RATE_LIMIT, transferFailure(503))
    }

    @Test fun pageSelectionCannotExpandOrShift() {
        assertEquals(0..4, downloadPages(5, 3, null))
        assertEquals(2..2, downloadPages(3, 3, 2))
        assertFailsWith<IllegalArgumentException> { downloadPages(2, 3, null) }
        assertFailsWith<IllegalArgumentException> { downloadPages(2, 3, 1) }
        assertFailsWith<IllegalArgumentException> { downloadPages(0, 0, null) }
        assertFailsWith<IllegalArgumentException> { downloadPages(3, 3, -1) }
        assertFailsWith<IllegalArgumentException> { downloadPages(3, 3, 3) }
    }
}
