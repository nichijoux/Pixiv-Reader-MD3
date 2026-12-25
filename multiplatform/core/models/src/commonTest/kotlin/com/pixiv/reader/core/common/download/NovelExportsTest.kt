package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.database.entity.DownloadStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelExportsTest {
    @Test fun aFailureCanBeRetriedWithoutUnlockingAnyOtherScopeOrFormat() {
        for (partial in listOf("partial", "partial_" + "a".repeat(64), "chapters:10,11")) {
            val book = DownloadTarget("novel", 3, "TXT", "")
            val series = book.copy(type = "series")
            val part = series.copy(scope = partial)
            val sample = listOf(
                series to "queued", part to "failed", book.copy(format = "EPUB") to "downloading",
                book to "done", part.copy(id = 4) to "running", book.copy(type = "ugoira") to "running",
                series to "failed", book.copy(id = 8) to "pending",
            )
            val result = novelExports(3, 3, sample, { it.first }, { it.second })
            assertTrue(result.active)
            assertEquals(DownloadStatus.DOWNLOADING, result.status("EPUB", null))
            assertNull(result.status("TXT", null))
            assertEquals(DownloadStatus.PENDING, result.status("TXT", ""))
            assertEquals(DownloadStatus.FAILED, result.status("TXT", partial))
            assertNull(result.status("EPUB", partial))
            assertNull(result.status("TXT", "chapters:10"))
            assertFalse(result.forSelection(4, 3).active)
            assertNull(result.forSelection(3, 9).headline)
            val failed = novelExports(null, 3, listOf(part), { it }, { "failed" })
            assertFalse(failed.active)
            assertEquals(part, failed.headline?.key)
        }
    }
}
