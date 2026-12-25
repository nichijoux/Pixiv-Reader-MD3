package com.pixiv.reader.feature.user

import com.google.gson.Gson
import com.pixiv.reader.feature.user.data.restoreIllust
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotRestoreTest {
    @Test
    fun zeroDimensionsUseDownloadSnapshot() {
        val item = com.pixiv.reader.feature.user.data.restoreIllust(
            """{"id":7,"width":0,"height":0}""", 7L, null, null, 640, 960,
        )
        assertEquals(640, item.width)
        assertEquals(960, item.height)
    }

    @Test fun dimensionsComeFromOneSourceAndMissingHistoryFieldsUseTheRow() {
        for (raw in listOf("""{"id":7,"width":320}""", """{"id":7,"kind":"ILLUST","height":1200}""")) {
            val item = restoreIllust(raw, 7L, null, null, 640, 960)
            assertEquals(640, item.width)
            assertEquals(960, item.height)
        }
        val history = restoreIllust(
            """{"id":7,"tags":[null],"user":{"id":31},"width":640,"height":960,"is_bookmarked":true}""",
            gson, 7L, "old title", "old cover",
        )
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
        val historyIllust = restoreIllust(
            """{"id":7,"title":"History","isBookmarked":true}""",
            7L, null, null, includeAccountState = false,
        )
        val savedForLater = restoreIllust(
            """{"id":8,"title":"Later","is_bookmarked":true}""",
            gson, 8L, null, null,
        )
        val novel = restoreNovelCardData(
            payloadJson = """{"id":9,"title":"Novel","isFavorite":true}""",
            fallbackId = 9L,
            fallbackTitle = null,
            fallbackCoverUrl = null,
            includeAccountState = false,
        )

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

        val restoredMuted = restoreNovelCardData(
            payloadJson = jsonWithZeroAndMuted,
            gson = gson,
            fallbackId = 1001L,
            fallbackTitle = "兜底标题",
            fallbackCoverUrl = null,
            fallbackFavoriteCount = 88,
            fallbackWordCount = 3200,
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
        val restoredUnmuted = restoreNovelCardData(
            payloadJson = jsonWithPositiveAndMissingMuted,
            gson = gson,
            fallbackId = 1002L,
            fallbackTitle = "兜底标题",
            fallbackCoverUrl = null,
            fallbackFavoriteCount = 10,
            fallbackWordCount = 20,
        )
        assertEquals(120, restoredUnmuted.favoriteCount)
        assertEquals(4500, restoredUnmuted.wordCount)
        assertFalse(restoredUnmuted.serverMuted)
    }
}
