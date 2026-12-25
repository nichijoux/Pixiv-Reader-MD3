package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.common.download.matchesDownloadQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class DownloadFiltersTest {
    @Test fun aliasesAndFormatLabelsSelectTheSameRowsOnBothHosts() {
        val rows = listOf("pending", "queued", "running", "downloading", "cancelled", "failed", "done", "unknown")
            .mapIndexed { id, state -> Triple(id, state, if (id % 2 == 0) "md" else "MARKDOWN") }
        val all = DownloadListFilter(DownloadQueueFilter.ALL, "", null)
        fun DownloadListFilter.select() = selectRows(rows, { it.second }, { it.third }) { _, query ->
            matchesDownloadQuery(query, "Book", "Writer", 71, "Wake")
        }
        assertSame(rows, all.select())
        val filter = DownloadListFilter(DownloadQueueFilter.FAILED, "WAke", "MARKDOWN")
        assertEquals(listOf(4, 5), filter.select().map { it.first })
        assertEquals(listOf(4, 5), filter.copy(query = "71").select().map { it.first })
        assertEquals(listOf(0, 1, 2, 3, 7), filter.copy(queue = DownloadQueueFilter.ACTIVE).select().map { it.first })
        assertEquals(listOf(6), filter.copy(queue = DownloadQueueFilter.DONE).select().map { it.first })
        assertEquals(emptyList(), filter.copy(format = "TXT").select())
        assertEquals(emptyList(), filter.copy(query = "7").select())
    }
}
