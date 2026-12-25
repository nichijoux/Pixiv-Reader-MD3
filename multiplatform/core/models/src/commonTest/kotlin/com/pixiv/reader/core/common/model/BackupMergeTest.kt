package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.LocalFilters
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackupMergeTest {
    @Test fun historyKeepsLocalOrFirstTieAndProgressKeepsTheLastOffset() {
        val history = listOf(
            BackupHistoryItem("manga", 1, "first", viewedAt = 9),
            BackupHistoryItem("illust", 1, "second", viewedAt = 9),
            BackupHistoryItem("novel", 1, "different", viewedAt = 7),
        )
        fun changes(local: Map<Pair<String, Long>, Long>) =
            history.newerRecords(local, { requireNotNull(it.targetType).storedKey(it.targetId) }, { it.viewedAt })
        assertEquals(listOf(history.first(), history.last()), changes(emptyMap()))
        assertEquals(listOf(history.last()), changes(mapOf("illust".storedKey(1) to 9L)))
        val rows = listOf(700, 5).map { BackupReadingProgressItem(12, charOffset = it, updatedAt = 8) }
        assertEquals(listOf(rows.last()), rows.newerRecords(mapOf(12L to 8L), { it.novelId }, { it.updatedAt }, true))
        assertEquals(emptyList(), rows.newerRecords(mapOf(12L to 9L), { it.novelId }, { it.updatedAt }, true))
    }

    @Test fun invalidKeysAreDroppedAndDisplayNamesSurviveRepeatedImports() {
        assertNull(BackupHistoryItem(null, 2).validHistory())
        assertNull(BackupReadLaterItem("novel", -1).validLater())
        assertNull(BackupSearchHistoryItem("   ").validSearch())
        assertNull(BackupReadingProgressItem().validProgress())
        val current = LocalFilters(users = mapOf(7L to "local"), tags = listOf("Sky"))
        val incoming = PreferencesBackupSnapshot(
            blockedUsers = listOf("7|remote", "8", "8|name|two", "0|test"), mutedTags = listOf("sky", " blue "),
            commentFilterRules = listOf("one", "one", "two"), blockedTargets = listOf("illust:9"),
        )
        val merged = current.mergeBackup(incoming)
        assertEquals(mapOf(7L to "local", 8L to "name|two"), merged.users)
        assertEquals(listOf("Sky", "blue"), merged.tags)
        assertEquals(listOf("one", "two"), merged.commentRules)
        assertEquals(setOf("illust:9"), merged.works)
        assertEquals(merged, merged.mergeBackup(incoming))
    }
}
