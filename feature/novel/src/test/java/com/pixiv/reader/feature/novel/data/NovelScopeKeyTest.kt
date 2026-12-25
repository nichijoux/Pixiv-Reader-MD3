package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.common.download.LEGACY_PARTIAL_SCOPE
import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.common.download.retryChapterIds

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** 下载范围键派生：区分同一小说的单本/整系列/部分分册下载索引条目。 */
class NovelScopeKeyTest {
    @Test fun workerReadsInlineIdsLegacyFlagAndNewScopeWithoutChangingKeys() {
        val ids = listOf(9L, 7L)
        val scope = novelScopeKey(42L, ids)
        assertEquals("partial", workerScope(42L, false, null, ids))
        assertEquals("partial", workerScope(42L, true, null, null))
        assertEquals(scope, workerScope(42L, true, scope, null))
        assertEquals(null, workerScope(42L, true, "series", null))
        assertEquals(null, workerScope(42L, false, scope, null))
        assertEquals(null, workerScope(42L, false, null, listOf(0L)))
        assertEquals(null, workerScope(null, true, "partial", null))
        assertEquals("series", workerScope(42L, false, null, null))
        assertEquals("", workerScope(null, false, null, null))
    }

    @Test
    fun committedFileRequiresSameSeriesAndOrderedChapters() {
        val original = committedMarkerName(42L, listOf(1L, 23L))
        assertEquals(original, committedMarkerName(42L, listOf(1L, 23L)))
        for (other in listOf(listOf(12L, 3L), listOf(23L, 1L), listOf(1L, 23L, 24L))) {
            org.junit.Assert.assertNotEquals(original, committedMarkerName(42L, other))
        }
        org.junit.Assert.assertNotEquals(original, committedMarkerName(43L, listOf(1L, 23L)))
        org.junit.Assert.assertNotEquals(".committed_path", original)
        assertEquals(".committed_path", committedMarkerName(null, listOf(1L)))
    }

    @Test
    fun largeSelectionKeepsWorkerInputConstant() {
        val ids = (1L..5000L).toList()
        val scope = novelScopeKey(42L, ids)
        val large = NovelExportQueue.exportInput(1L, 42L, scope, NovelExportFormat.TXT)
        assertEquals(scope, large.getString(NovelExportWorker.KEY_SCOPE))
        assertEquals(novelScopeKey(42L, listOf(1L)).length, scope.length)
        assertEquals(true, large.getBoolean(NovelExportWorker.KEY_PARTIAL, false))
        assertEquals(null, large.getLongArray(NovelExportWorker.KEY_CHAPTER_IDS))
        assertEquals(ids, retryChapterIds("""{"chapterIds":$ids}"""))
        val full = NovelExportQueue.exportInput(1L, 42L, "series", NovelExportFormat.TXT)
        assertEquals(false, full.getBoolean(NovelExportWorker.KEY_PARTIAL, true))
    }

    @Test
    fun partialRetryRequiresAllOriginalChapterIds() {
        assertEquals(listOf(7L, 8000000000L), retryChapterIds("""{"chapterIds":[7,8000000000]}"""))
        for (bad in listOf(null, "{", "{}", "[]", "[0]", "[1,-2]", "[1,null]", "[2.5]", "[1,\"2\"]")) {
            assertEquals(null, retryChapterIds("""{"chapterIds":$bad}"""))
        }
    }


    @Test
    fun `single download uses empty key`() {
        assertEquals("", novelScopeKey(seriesId = null, chapterIds = null))
        assertEquals("", novelScopeKey(seriesId = null, chapterIds = emptyList()))
        // 非法 seriesId（<=0）按单本处理
        assertEquals("", novelScopeKey(seriesId = 0L, chapterIds = null))
        assertEquals("", novelScopeKey(seriesId = -5L, chapterIds = listOf(1L)))
    }

    @Test
    fun `full series download uses series key`() {
        assertEquals("series", novelScopeKey(seriesId = 42L, chapterIds = null))
        assertEquals("series", novelScopeKey(seriesId = 42L, chapterIds = emptyList()))
    }

    @Test
    fun partialExportsAreKeyedBySeriesAndSelectedSet() {
        val scope = novelScopeKey(42L, listOf(7L, 8L))
        assertEquals(scope, novelScopeKey(42L, listOf(8L, 7L, 8L)))
        assertNotEquals(scope, novelScopeKey(42L, listOf(9L, 10L)))
        assertNotEquals(scope, novelScopeKey(43L, listOf(7L, 8L)))
        assertNotEquals(scope, LEGACY_PARTIAL_SCOPE)
    }

    @Test
    fun partialRetryRejectsMismatchedPayloadAndPreservesLegacySelection() {
        val entry = DownloadEntryEntity(
            targetId = 1L, targetType = "novel", seriesId = 42L,
            scopeKey = novelScopeKey(42L, listOf(7L, 8L)),
            payloadJson = """{"chapterIds":[7,8]}""",
        )
        assertEquals(listOf(7L, 8L), NovelExportQueue.partialChapterIds(entry))
        assertEquals(null, NovelExportQueue.partialChapterIds(entry.copy(payloadJson = """{"chapterIds":[7]}""")))
        val legacy = entry.copy(scopeKey = "partial")
        assertEquals(listOf(7L, 8L), NovelExportQueue.partialChapterIds(legacy))
        val input = NovelExportQueue.exportInput(1L, 42L, legacy.scopeKey, NovelExportFormat.TXT)
        assertEquals("partial", input.getString(NovelExportWorker.KEY_SCOPE))
        assertEquals(true, input.getBoolean(NovelExportWorker.KEY_PARTIAL, false))
    }
}
