package com.pixiv.reader.core.common.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BatchPageTest {
    @Test fun eligibilityPrecedesQuotaAndVisitedCursorsStopOnlyTheirPhase() {
        val options = UserBatchOptions(true, true, true, "TXT", 2, true, true, false)
        assertTrue(options.validSelection)
        assertEquals(listOf("illust", "manga", "novel"), options.phases)
        assertFalse(options.copy(maxPerCategory = 101).validSelection)
        assertFalse(options.copy(novelFormat = "GIF").validSelection)
        assertFalse(options.copy(includeIllust = false, includeManga = false, includeNovel = false).validSelection)
        val seen = mutableSetOf<Int>()
        fun page(limit: Int) = collectBatchPage(limit, 0, "b", "a", setOf("a", "b"), (0..7).toList()) { id ->
            id.takeIf {
                eligibleBatchItem(it.toLong(), if (it == 1) 77L else 10L, 10L, it != 2, it == 3, it == 4, true)
                    && seen.add(it)
            }
        }
        val limited = page(2)
        assertEquals(listOf(5, 6), limited.items)
        assertEquals(2, limited.collected)
        assertFalse(limited.stalled)
        val follow = page(2)
        assertTrue(follow.stalled)
        assertEquals(listOf(7), follow.items)
    }

    @Test fun deferralDoesNotCountAsCompletionAndOnlyFailuresCanRetry() {
        val count = listOf("pending", "running", "done", "failed", "skipped", "done")
            .fold(BatchCounts(0, 0, 0)) { counts, status -> counts.record(status) }
        assertEquals(BatchCounts(2, 1, 1), count)
        assertEquals(BatchStage.PARTIAL_FAILED, finishedBatch(count.failed))
        assertEquals(BatchStage.DONE, finishedBatch(0))
        for (stage in BatchStage.entries) {
            assertEquals(stage == BatchStage.PARTIAL_FAILED || stage == BatchStage.FAILED, stage.canResume())
        }
        assertTrue(BatchStage.PAUSED_AUTH.canResume(allowAuth = true))
    }
}
