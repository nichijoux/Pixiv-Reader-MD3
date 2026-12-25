package com.pixiv.reader.shared.library

import com.pixiv.reader.feature.user.ui.DownloadListFilter
import com.pixiv.reader.feature.user.ui.DownloadQueueFilter
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Download
import com.pixiv.reader.shared.DownloadKey
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class DesktopLinkRequestTest {
    @Test fun originalPagesAndSelectionStayFixedAfterRefresh() {
        val urls = mutableListOf("https://img/0", "https://img/1")
        val work = Work(5, Kind.MANGA, "book", Creator(7, "writer"), originals = urls, pageCount = 2)
        val first = Download(DownloadKey("illust", 5, "original", "1"), work, 13, "done", 1f)
        val rows = mutableListOf(first, first.copy(key = first.key.copy(scope = ""), state = "running"))
        val filter = DownloadListFilter(DownloadQueueFilter.DONE, "WRiter", "")
        var live = true
        val request = downloadLinkRequest(true, rows, filter) { live }
        urls.clear()
        rows.clear()
        val page = request.targets().single().exportSnapshot()
        assertEquals(1, page.pageIndex)
        assertEquals(listOf("https://img/0", "https://img/1"), page.originals)
        assertEquals(listOf(1, null), request.targets(true).map { it.exportSnapshot().pageIndex })
        live = false
        assertFalse(request.current())
    }

    @Test fun mixedKeysInvalidPagesAndBogusAnimationsAreRejected() {
        val first = Download(DownloadKey("illust", 5, "original"), Work(5, Kind.ILLUST, "book", Creator(7, "name")),
            13, "failed", 0f)
        for (key in listOf(first.key.copy(id = 7), first.key.copy(type = "novel"), first.key.copy(format = "zip"),
            first.key.copy(scope = "-1"), first.key.copy(scope = "01"), first.key.copy(scope = "1"))) {
            assertFailsWith<IllegalArgumentException> { first.copy(key = key).exportSnapshot() }
        }
    }
}
