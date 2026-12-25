package com.pixiv.reader.core.data

import com.pixiv.reader.core.common.download.novelExports
import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.database.dao.NovelExportRow
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadWindowTest {
    @Test fun activeLegacySelectionLocksOnlyTheSameChaptersAndFormat() {
        val single = NovelExportRow(7, null, "EPUB", "", "failed", null)
        val series = single.copy(targetId = 9, seriesId = 7, scopeKey = "series", status = "pending")
        val partial = series.copy(scopeKey = "partial", legacySelection = """{"chapterIds":[8,9]}""")
        val rows = listOf(single, series, partial, partial.copy(format = "TXT", legacySelection = null))
        val projected = novelExports(7, 7, rows, NovelExportRow::exportTarget, NovelExportRow::status)
        assertEquals(DownloadStatus.FAILED, projected.status("EPUB", null))
        assertEquals(DownloadStatus.PENDING, projected.status("EPUB", ""))
        val range = novelScopeKey(7, listOf(9, 8))
        assertEquals(DownloadStatus.PENDING, projected.status("EPUB", range))
        assertEquals(null, projected.status("TXT", range))
        assertEquals(null, projected.status("EPUB", novelScopeKey(7, listOf(9))))
    }

    private val rows = List(1000) { index -> DownloadEntryEntity(index.toLong(), "illust") }

    @Test
    fun `稀疏搜索跨块加载且多找一条就停止`() = runTest {
        val offsets = mutableListOf<Int>()
        val window = searchDownloadWindow(rows.take(100), 100, 2, { it.targetId in listOf(4L, 142L, 301L) }) {
            offsets.add(it)
            rows.drop(it).take(100)
        }
        assertEquals(listOf(4L, 142L, 301L), window.map { it.targetId })
        assertEquals(listOf(100, 200, 300), offsets)
    }

    @Test
    fun `没有结果的最后一块不再继续查询`() = runTest {
        val window = searchDownloadWindow(rows.take(256), 256, 60, { false }) { offset ->
            assertTrue(offset < rows.size)
            rows.drop(offset).take(256)
        }
        assertTrue(window.isEmpty())
    }

    @Test
    fun `跨块重复项只保留一次而同一本小说不同范围保留两条`() = runTest {
        val first = DownloadEntryEntity(1, "novel", format = "TXT")
        val series = first.copy(scopeKey = "series")
        val window = searchDownloadWindow(listOf(first, series), 2, 20, { true }) {
            listOf(series.copy(title = "new"))
        }
        assertEquals(listOf(first, series.copy(title = "new")), window)
    }
}
