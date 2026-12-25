package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLinkRequestTest {
    private val first = DownloadEntryEntity(
        targetType = "ugoira",
        targetId = 1L,
        title = "作品 A",
        authorId = 10L,
        authorName = "Artist",
        format = "MP4",
        status = DownloadEntryEntity.STATUS_DONE,
    )
    private val entries = listOf(
        first,
        first.copy(targetId = 2L, format = "GIF"),
        first.copy(targetId = 3L, status = DownloadEntryEntity.STATUS_FAILED),
        first.copy(targetId = 4L, authorName = "Other"),
        first.copy(targetId = 5L, status = DownloadEntryEntity.STATUS_DOWNLOADING),
        first.copy(targetId = 6L, status = DownloadEntryEntity.STATUS_PENDING),
    )

    @Test
    fun `复制和分享均默认复用列表的搜索状态和格式组合，只有明确选择才包含全部`() {
        val filter = DownloadListFilter(DownloadQueueFilter.DONE, "artIST", "MP4")
        assertEquals(listOf(first), filter.select(entries))
        for (share in listOf(true, false)) {
            val request = DownloadLinkRequest(share, entries, filter)
            assertEquals(filter.select(entries), request.targets())
            assertEquals(entries, request.targets(includeAll = true))
            assertEquals(listOf(first), request.targets(includeAll = false))
        }
    }

    @Test
    fun `无匹配结果绝不回退到全部，空筛选保持原始顺序`() {
        val filter = DownloadListFilter(DownloadQueueFilter.ALL, "missing", null)
        assertTrue(DownloadLinkRequest(false, entries, filter).targets().isEmpty())
        val unfiltered = filter.copy(query = "")
        assertEquals(entries, DownloadLinkRequest(true, entries, unfiltered).targets())
    }

    @Test
    fun `导出不受当前六十条可见窗口限制`() {
        val all = List(170) { index -> first.copy(targetId = index.toLong(), title = "作品 $index") }
        val filter = DownloadListFilter(DownloadQueueFilter.DONE, "作品 16", "MP4")
        val request = DownloadLinkRequest(true, all, filter)
        assertEquals(listOf(16L) + (160L..169L), request.targets().map { it.targetId })
        assertEquals(all, request.targets(includeAll = true))
    }

    @Test
    fun `旧版作者可以从转义的小说快照中匹配且忽略损坏快照`() {
        val legacy = DownloadEntryEntity(13L, "novel", format = "TXT", payloadJson = """{"authorName":"\u4f5c\u8005"}""")
        val damaged = legacy.copy(targetId = 14L, payloadJson = "{作者")
        val filter = DownloadListFilter(DownloadQueueFilter.ALL, "作者", null)
        assertEquals(listOf(legacy), filter.select(listOf(legacy, damaged)))
    }

    @Test
    fun `后台下载更新不改变待确认范围`() {
        val records = entries.toMutableList()
        val filter = DownloadListFilter(DownloadQueueFilter.DONE, "Artist", "MP4")
        val request = DownloadLinkRequest(true, records, filter)
        records.clear()
        assertEquals(listOf(first), request.targets())
        assertEquals(entries, request.targets(includeAll = true))
    }

    @Test fun seriesAndLegacyMetadataHaveTheSameFilterSemantics() {
        val book = DownloadEntryEntity(41, "novel", status = "failed", format = "MARKDOWN", seriesTitle = "Wake")
        val old = book.copy(targetId = 42, seriesTitle = null, payloadJson = """{"seriesTitle":"Wake","authorId":71}""")
        val rows = listOf(book, old, book.copy(targetId = 43, format = "TXT"), old.copy(targetId = 44, status = "queued"))
        val filter = DownloadListFilter(DownloadQueueFilter.FAILED, "WAke", "MARKDOWN")
        assertEquals(listOf(book, old), filter.select(rows))
        assertEquals(listOf(old), filter.copy(query = "71").select(rows))
        assertTrue(filter.copy(query = "7").select(rows).isEmpty())
    }

    @Test
    fun `进行中包含排队和下载中，失败允许按作者 ID 搜索`() {
        val active = DownloadListFilter(DownloadQueueFilter.ACTIVE, "作品 A", null)
        assertEquals(listOf(5L, 6L), active.select(entries).map { it.targetId })
        val failed = DownloadListFilter(DownloadQueueFilter.FAILED, "10", null)
        assertEquals(listOf(3L), failed.select(entries).map { it.targetId })
    }
}
