package com.pixiv.reader.core.common.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredRecordsTest {
    @Test fun onlyImageAliasesShareTheSameKey() {
        assertEquals("illust", StoredCategory.find("manga")?.type)
        assertEquals("illust", StoredCategory.find("ugoira")?.type)
        assertEquals(listOf("user"), StoredCategory.aliases("user"))
        assertEquals(listOf("novel"), StoredCategory.aliases("novel"))
        assertNull(StoredCategory.find("article"))
        assertEquals(listOf("unknown"), StoredCategory.aliases("unknown"))
    }

    @Test fun undoInsertsOnlyLatestMissingRowsInOriginalOrder() {
        val rows = listOf(1 to "top", 2 to "repeat", 3 to "last", 1 to "stale")
        assertEquals(listOf(rows[2], rows[0]), rows.missingRecords(setOf(2)) { it.first })
        assertEquals(emptyList(), rows.missingRecords(setOf(1, 2, 3)) { it.first })
    }
}
