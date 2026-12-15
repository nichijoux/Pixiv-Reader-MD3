package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.feature.user.data.BackupCodec.toEntityOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCodecTest {
    @Test
    fun historyMergeKeepsNewestPerTypeAndIdRegardlessOfOrder() {
        val local = mapOf(("novel" to 1L) to 10L, ("novel" to 2L) to 20L)
        val rows = listOf(
            BackupHistoryItem("novel", 1L, viewedAt = 9),
            BackupHistoryItem("novel", 2L, viewedAt = 20),
            BackupHistoryItem("illust", 1L, viewedAt = 8),
            BackupHistoryItem("illust", 1L, viewedAt = 7),
        ).mapNotNull { it.toEntityOrNull() }
        for (input in listOf(rows, rows.reversed())) {
            assertEquals(listOf(rows[2]), input.newerRecords(local, { it.targetType to it.targetId }, { it.viewedAt }))
        }
    }

    @Test
    fun missingTimestampCannotOverrideLocalRecord() {
        val search = BackupSearchHistoryItem("cat").toEntityOrNull()!!
        val rows = listOf(search, search.copy(searchedAt = 12))
        assertEquals(0L, search.searchedAt)
        assertEquals(0L, BackupReadLaterItem("novel", 1L).toEntityOrNull()!!.addedAt)
        assertEquals(listOf(rows.last()), rows.newerRecords(mapOf("cat" to 10L), { it.keyword }, { it.searchedAt }))
    }


    @Test
    fun `round-trip preserves preferences and records`() {
        val doc = LocalBackupDocument(
            schemaVersion = LocalBackupDocument.CURRENT_SCHEMA_VERSION,
            appVersion = "0.7.2-beta.1",
            exportedAt = 1_700_000_000_000L,
            preferences = PreferencesBackupSnapshot(
                themeMode = 2,
                waterfallColumnsPortrait = 3,
                illustCompactCard = true,
                mutedTags = listOf("spoiler", "ai"),
                blockedUsers = listOf("42|Artist"),
                defaultBookmarkPrivate = true,
            ),
            browseHistory = listOf(
                BackupHistoryItem(targetType = "illust", targetId = 1001L, title = "Art", viewedAt = 123L),
            ),
            readLater = listOf(
                BackupReadLaterItem(targetType = "novel", targetId = 2002L, title = "Story", addedAt = 456L),
            ),
            searchHistory = listOf(
                BackupSearchHistoryItem(keyword = "landscape", searchedAt = 789L),
            ),
            readingProgress = listOf(
                BackupReadingProgressItem(novelId = 3003L, percentage = 65, charOffset = 420, updatedAt = 999L),
            ),
        )

        val encoded = BackupCodec.encode(doc)
        val decoded = BackupCodec.decode(encoded)

        assertEquals(doc, decoded)
        assertEquals(1001L, decoded.browseHistory!!.single().toEntityOrNull()!!.targetId)
        assertEquals(2002L, decoded.readLater!!.single().toEntityOrNull()!!.targetId)
        assertEquals("landscape", decoded.searchHistory!!.single().toEntityOrNull()!!.keyword)
        assertEquals(65, decoded.readingProgress!!.single().toEntityOrNull()!!.percentage)
    }

    @Test
    fun `missing fields and invalid records are safely filtered`() {
        val minimalJson = """
            {
              "schemaVersion": 1,
              "browseHistory": [null, {"targetType": "", "targetId": 10}, {"targetType": "illust", "targetId": 0}],
              "searchHistory": [null, {"keyword": "   "}],
              "readingProgress": [{"novelId": 0, "percentage": 500}]
            }
        """.trimIndent()

        val decoded = BackupCodec.decode(minimalJson)
        assertNull(decoded.preferences)
        assertEquals(0, decoded.browseHistory.orEmpty().mapNotNull { it.toEntityOrNull() }.size)
        assertEquals(0, decoded.searchHistory.orEmpty().mapNotNull { it.toEntityOrNull() }.size)
        assertEquals(0, decoded.readingProgress.orEmpty().mapNotNull { it.toEntityOrNull() }.size)
    }

    @Test
    fun `unsupported schema version throws IllegalArgumentException`() {
        val futureJson = """{"schemaVersion": 99}"""
        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.decode(futureJson)
        }
    }
}
