package com.pixiv.reader.core.common.model

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadingPositionTest {
    @Test fun sourcesRetainTheirOwnKeys() {
        assertEquals(ReadingSource.ONLINE, ReadingSource.from(""))
        for (source in listOf("TXT:", "EPUB:partial:abc", "TXT:partial_sample", "/one.txt", "C:/one.txt")) {
            assertEquals(ReadingSource.LOCAL, ReadingSource.from(source))
        }
        assertEquals(ReadingSource.IMAGE, ReadingSource.from("image:illust:original:"))
    }

    @Test fun invalidAndDuplicateRowsDoNotShortenTheReadingList() = runTest {
        val pages = mutableListOf<Int>()
        val visible = recentReadings(
            fetch = { offset ->
                pages.add(offset)
                (offset until offset + READING_BATCH).toList()
            },
            resolve = { index -> index.takeIf { it >= 100 } },
            key = { (it / 2).toLong() to "file" },
        )
        assertEquals((100..138 step 2).toList(), visible)
        assertEquals(listOf(0, 32, 64, 96, 128), pages)
    }

    @Test fun newestValidAnchorCanMoveBackwardsAndIgnoresOldEditions() {
        val old = ReadingCandidate("download", 700, 30, 2)
        val recent = ReadingCandidate("picked", 5, 31, 1)
        val broken = ReadingCandidate("broken", -1, 32, 3)
        assertEquals("picked", listOf(old, recent, broken).latestReading())
        assertEquals("picked", listOf(recent, old).latestReading(31))
        assertEquals("download", listOf(recent, old.copy(stamp = 31)).latestReading())
        assertEquals("picked", listOf(old, recent.copy(offset = 0)).latestReading())
        assertNull(listOf(broken, recent, old).latestReading(32))
    }
}
