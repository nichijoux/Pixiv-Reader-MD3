package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.database.entity.DownloadStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DownloadTargetTest {
    @Test fun listRowsShareActionAndSearchRulesWithoutConvertingKeys() {
        val key = DownloadTarget("illust", 41, "", pageScope(1))
        for (state in listOf("queued", "running", "pending", "downloading", "done", "failed", "cancelled", "?")) {
            val row = DownloadRow(key, state, managed = false)
            assertEquals(key, row.target)
            assertEquals(state in setOf("queued", "running", "pending", "downloading"), row.canCancel)
            assertEquals(state in setOf("done", "failed", "cancelled", "?"), row.canRemove)
            assertEquals(state in setOf("failed", "cancelled"), row.canRetry)
            val batched = DownloadRow(key, state, managed = true)
            assertFalse(batched.canRetry || batched.canCancel || batched.canRemove)
            assertFalse(DownloadRow(key, state, managed = false, validSnapshot = false).canRetry)
        }
        assertTrue(matchesDownloadQuery("seR", null, null, null, "Series"))
        assertTrue(matchesDownloadQuery("41", null, null, 41, null))
        assertFalse(matchesDownloadQuery("4", null, null, 41, null))
        assertFalse(matchesDownloadQuery("0", null, null, 0, null))
    }

    @Test fun publishingRequiresCompleteBytesAndOneSafeLeafName() {
        assertTrue(completeFile(1))
        assertTrue(completeFile(9, 9))
        assertFalse(completeFile(0))
        assertFalse(completeFile(0, 0))
        assertFalse(completeFile(8, 9))
        assertFalse(completeFile(10, 9))
        assertEquals("p.1 (2).jpg", publicationName("p.1.jpg", 2))
        assertEquals("novel_41.txt", publicationName("novel.txt", 1, 41))
        assertEquals("novel_41_1.txt", publicationName("novel.txt", 2, 41))
        assertEquals("chapter_41", publicationName("chapter", 1, 41))
        assertEquals("_NuL (1).png", publicationName("NuL.png", 1))
        assertEquals("_lPt².pdf", publicationName("lPt².pdf"))
        assertEquals("company.txt", publicationName("company.txt"))
        assertEquals("中_文", publicationName("中\u0000文. "))
        for (name in listOf(".", "..", "../image", "a\\b", "c:photo", " ", "/")) {
            assertFailsWith<IllegalArgumentException> { publicationName(name) }
        }
    }

    @Test fun hostStatesShareDecisionsButUnknownStatesNeverGrantRights() {
        val target = DownloadTarget("illust", 1, "", "page:0")
        for (state in listOf("queued", "running", "pending", "downloading", "done", "failed", "cancelled", "?")) {
            assertEquals(state in listOf("failed", "cancelled"), target.canRetry(state, false))
            assertEquals(state in listOf("queued", "running", "pending", "downloading"), target.canCancel(state, false))
            assertEquals(state == "running" || state == "downloading", target.canPublish(state, true))
            assertFalse(target.canRetry(state, true))
            assertFalse(target.canCancel(state, true))
            assertFalse(target.canPublish(state, false))
            assertFalse(mayEnqueue(state, false, true, false))
            assertFalse(mayEnqueue(state, true, false, false))
            assertFalse(mayEnqueue(state, false, false, true))
        }
        assertFalse(mayEnqueue("?", false, false, false))
        assertTrue(mayEnqueue(null, false, false, false))
        assertTrue(mayEnqueue("failed", false, false, false))
        assertEquals(DownloadStatus.DOWNLOADING, DownloadStatus.read("running"))
        assertFalse(ownsDownload(0, 0))
        assertFalse(ownsDownload(1, 2))
        assertFalse(ownsDownload(1, 1, false))
        assertTrue(ownsDownload(1, 1))
    }

    @Test fun formatsAndHostScopesDoNotCollapse() {
        val targets = listOf(
            DownloadTarget("illust", 41, downloadFormat("original"), ""),
            DownloadTarget("illust", 41, "", pageScope(0)),
            DownloadTarget("illust", 41, "", pageScope(1)),
            DownloadTarget("ugoira", 41, downloadFormat("mp4"), ""),
            DownloadTarget("ugoira", 41, "GIF", ""),
            DownloadTarget("novel", 41, downloadFormat("md"), ""),
            DownloadTarget("novel", 41, "EPUB", "series"),
            DownloadTarget("novel", 41, "EPUB", "partial"),
            DownloadTarget("novel", 41, "EPUB", "partial_" + "a".repeat(64)),
            DownloadTarget("series", 41, "EPUB", ""),
            DownloadTarget("series", 41, "EPUB", "chapters:2,1"),
        )
        assertTrue(targets.all { it.supported })
        assertEquals(targets.size, targets.distinct().size)
        for (scope in listOf("page:", "page:-1", "page:01", "page:2147483648", "1", "series")) {
            assertFalse(targets.first().copy(scope = scope).supported)
        }
        assertFalse(targets.last().copy(scope = "chapters:").supported)
        assertFalse(targets.last().copy(scope = "chapters:0,1").supported)
        assertFalse(targets.last().copy(format = "ZIP").supported)
    }
}
