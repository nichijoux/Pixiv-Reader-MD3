package com.pixiv.reader.core.network.novel

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeriesContentsTest {
    @Test fun countUsesAllDistinctChaptersBeforeApplyingVisibility() = runTest {
        val cursors = mutableListOf<String?>()
        val all = readSeriesContents(maxPages = 2, keyOf = { it }) { cursor ->
            cursors += cursor
            if (cursor == null) SeriesChapterPage(listOf(9, 3, 9), "after-3", 3, false)
            else SeriesChapterPage(listOf(3, 5), "", 3, true)
        }
        assertEquals(listOf(null, "after-3"), cursors)
        assertEquals(listOf(9, 3, 5), all.chapters)
        assertTrue(all.canExportWhole)
        assertEquals(false, all.watched)
        val partial = all.visible { it != 3 }
        assertEquals(listOf(9, 5), partial.chapters)
        assertTrue(partial.filtered)
        assertFalse(partial.canExportWhole)
        assertFalse(partial.visible { true }.canExportWhole)
        assertFalse(all.visible { false }.canExportWhole)
        assertEquals(3, all.chapters.size)
    }

    @Test fun filteredAndExplicitSelectionsNeverBecomeWholeBooks() {
        val all = SeriesContents(listOf(8L, 1L, 3L), filtered = false)
        assertTrue(all.select(null) { it }!!.whole)
        val visible = all.visible { it != 1L }
        assertFalse(visible.select(null) { it }!!.whole)
        assertEquals(listOf(8L, 3L), visible.select(listOf(3L, 8L)) { it }!!.chapters)
        assertFalse(all.select(listOf(8L, 1L, 3L)) { it }!!.whole)
        assertNull(visible.select(listOf(1L)) { it })
        assertNull(visible.select(emptyList()) { it })
        assertNull(visible.visible { false }.select(null) { it })
    }

    @Test fun missingForeignOrMovingChaptersDoNotBecomeAWholeBook() = runTest {
        assertFailsWith<SeriesChapterPaginationException> {
            readSeriesContents(2, keyOf = { it }) { SeriesChapterPage(listOf(3, 3), null, expected = 2) }
        }
        assertFailsWith<SeriesChapterPaginationException> {
            readSeriesContents(2, keyOf = { id: Int -> id.takeIf { it > 0 } }) {
                SeriesChapterPage(listOf(1, 0), null)
            }
        }
        assertFailsWith<SeriesChapterPaginationException> {
            readSeriesContents(2, keyOf = { it }) { cursor ->
                if (cursor == null) SeriesChapterPage(listOf(1), "next", 3)
                else SeriesChapterPage(listOf(2), null, 2)
            }
        }
        assertFailsWith<SeriesChapterPaginationException> {
            readSeriesContents(2, maxChapters = 1, keyOf = { it }) { SeriesChapterPage(listOf(1, 2), null) }
        }
        assertFailsWith<SeriesChapterPaginationException> {
            readSeriesContents(5, keyOf = { it }) { SeriesChapterPage(listOf(1), "again") }
        }
    }
}
