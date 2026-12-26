package com.pixiv.reader.feature.user

import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.network.model.image
import com.pixiv.reader.core.network.model.novel
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotRestoreTest {
    @Test
    fun zeroDimensionsUseDownloadSnapshot() {
        val item = StoredPayload(7L, null, null, """{"id":7,"width":0,"height":0}""")
            .image(width = 640, height = 960)
        assertEquals(640, item.width)
        assertEquals(960, item.height)
    }

    @Test fun dimensionsComeFromOneSourceAndMissingHistoryFieldsUseTheRow() {
        for (raw in listOf("""{"id":7,"width":320}""", """{"id":7,"kind":"ILLUST","height":1200}""")) {
            val item = StoredPayload(7L, null, null, raw).image(width = 640, height = 960)
            assertEquals(640, item.width)
            assertEquals(960, item.height)
        }
        val history = StoredPayload(
            7L, "old title", "old cover",
            """{"id":7,"tags":[null],"user":{"id":31},"width":640,"height":960,"is_bookmarked":true}""",
        ).image(gson)
        assertEquals("old title", history.title)
        assertEquals("old cover", history.image_urls?.medium)
        assertEquals(31L, history.user?.id)
        assertEquals(640, history.width)
        assertEquals(960, history.height)
        assertTrue(history.tags.orEmpty().isEmpty())
        assertNull(history.is_bookmarked)
    }

    private val gson = Gson()

    @Test
    fun sharedSnapshotsDoNotRestorePreviousAccountState() {
        val historyIllust = StoredPayload(7L, null, null, """{"id":7,"title":"History","isBookmarked":true}""")
            .image(includeAccountState = false)
        val savedForLater = StoredPayload(8L, null, null, """{"id":8,"title":"Later","is_bookmarked":true}""").image(gson)
        val novel = StoredPayload(9L, null, null, """{"id":9,"title":"Novel","isFavorite":true}""")
            .novel(includeAccountState = false)

        assertEquals("History", historyIllust.title)
        assertNull(historyIllust.is_bookmarked)
        assertEquals("Later", savedForLater.title)
        assertNull(savedForLater.is_bookmarked)
        assertEquals("Novel", novel.title)
        assertFalse(novel.isFavorite)
    }

    @Test
    fun `restoreNovelCardData 缺失计数回退兜底值并恢复 serverMuted`() {
        val jsonWithZeroAndMuted = """
            {
              "id": 1001,
              "title": "标题",
              "favoriteCount": 0,
              "wordCount": 0,
              "serverMuted": true
            }
        """.trimIndent()

        val restoredMuted = StoredPayload(1001L, "兜底标题", null, jsonWithZeroAndMuted).novel(
            gson, NovelCardData(1001L, "兜底标题", null, 0, "", null, null, null, null, 88, 3200),
        )
        assertEquals(88, restoredMuted.favoriteCount)
        assertEquals(3200, restoredMuted.wordCount)
        assertTrue(restoredMuted.serverMuted)

        val jsonWithPositiveAndMissingMuted = """
            {
              "id": 1002,
              "title": "标题2",
              "favoriteCount": 120,
              "wordCount": 4500
            }
        """.trimIndent()
        val restoredUnmuted = StoredPayload(1002L, "兜底标题", null, jsonWithPositiveAndMissingMuted).novel(
            gson, NovelCardData(1002L, "兜底标题", null, 0, "", null, null, null, null, 10, 20),
        )
        assertEquals(120, restoredUnmuted.favoriteCount)
        assertEquals(4500, restoredUnmuted.wordCount)
        assertFalse(restoredUnmuted.serverMuted)
    }
}
