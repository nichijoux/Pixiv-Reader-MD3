package com.pixiv.reader.feature.novel.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** 下载范围键派生：区分同一小说的单本/整系列/部分分册下载索引条目。 */
class NovelScopeKeyTest {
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
        val large = NovelExportQueue.exportInput(1L, 42L, ids, NovelExportFormat.TXT)
        assertEquals(NovelExportQueue.exportInput(1L, 42L, listOf(1L), NovelExportFormat.TXT), large)
        assertEquals(true, large.getBoolean(NovelExportWorker.KEY_PARTIAL, false))
        assertEquals(null, large.getLongArray(NovelExportWorker.KEY_CHAPTER_IDS))
        assertEquals(ids, NovelExportQueue.retryChapterIds("""{"chapterIds":$ids}"""))
        val full = NovelExportQueue.exportInput(1L, 42L, emptyList(), NovelExportFormat.TXT)
        assertEquals(false, full.getBoolean(NovelExportWorker.KEY_PARTIAL, true))
    }

    @Test
    fun partialRetryRequiresAllOriginalChapterIds() {
        assertEquals(listOf(7L, 8000000000L), NovelExportQueue.retryChapterIds("""{"chapterIds":[7,8000000000]}"""))
        for (bad in listOf(null, "{", "{}", "[]", "[0]", "[1,-2]", "[1,null]", "[2.5]", "[1,\"2\"]")) {
            assertEquals(null, NovelExportQueue.retryChapterIds("""{"chapterIds":$bad}"""))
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
    fun `partial download uses partial key`() {
        assertEquals("partial", novelScopeKey(seriesId = 42L, chapterIds = listOf(7L, 8L)))
    }
}
