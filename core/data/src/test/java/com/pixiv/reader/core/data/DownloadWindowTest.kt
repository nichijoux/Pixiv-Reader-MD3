package com.pixiv.reader.core.data

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadWindowTest {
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
