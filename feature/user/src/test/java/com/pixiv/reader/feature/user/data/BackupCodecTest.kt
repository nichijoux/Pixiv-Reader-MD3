package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.network.model.image
import com.pixiv.reader.core.network.model.novel
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.common.model.newerRecords
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.feature.user.data.BackupCodec.toBackupItem
import com.pixiv.reader.feature.user.data.BackupCodec.toEntityOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/$name-v1.json")).readText()

    @Test fun imageHintsNeverExportSignedQueriesOrFragmentsAndKeepPageSlots() {
        val clean = "https://i.pximg.net/41_p1.jpg"
        val hint = "$clean?signature=private-query#private-fragment"
        val data = LocalBackupDocument(browseHistory = listOf(BackupHistoryItem(
            targetType = "illust", targetId = 41, title = "book", coverUrl = hint,
            payloadJson = """{"authorAvatarUrl":"$clean#private-avatar","originalUrls":["file:///private-file","$hint"]}""",
        )))
        val encoded = BackupCodec.encode(data)
        assertFalse(encoded.contains("private-"))
        val row = BackupCodec.decode(encoded).browseHistory!!.single()
        assertEquals(clean, row.coverUrl)
        val payload = JsonParser.parseString(row.payloadJson).asJsonObject
        assertEquals(clean, payload["authorAvatarUrl"].asString)
        assertEquals(listOf("", clean), payload["originalUrls"].asJsonArray.map { it.asString })
    }

    @Test
    fun portableProjectionRetainsGeometryButDropsEmbeddedDeviceAndAccountFields() {
        val imported = BackupCodec.decode(fixture("portable"))
        val output = BackupCodec.encode(imported)
        assertFalse(output.contains("drop-local"))
        assertFalse(output.contains("isBookmarked"))
        assertFalse(output.contains("2010-01-01"))
        val restored = BackupCodec.decode(output)
        assertNull(restored.browseHistory!!.first().coverUrl)
        val image = restored.browseHistory!!.first()
        val art = StoredPayload(image.targetId, image.title, image.coverUrl, image.payloadJson).image()
        assertEquals(720 to 960, art.width to art.height)
        assertEquals("Iris", art.user?.name)
        val slots = JsonParser.parseString(image.payloadJson).asJsonObject.getAsJsonArray("originalUrls")
        assertEquals("https://i.pximg.net/41_p1.jpg", slots[1].asString)
        val later = restored.readLater!!.single()
        val manga = StoredPayload(later.targetId, later.title, later.coverUrl, later.payloadJson).image(Gson())
        assertEquals("Iris", manga.user?.name)
        assertEquals(2, manga.meta_pages?.size)
        assertEquals("https://i.pximg.net/52_p1.jpg", manga.meta_pages?.get(1)?.image_urls?.original)
        assertEquals(5, restored.readingProgress!!.last().toEntityOrNull()?.charOffset)
        assertEquals(100, restored.readingProgress!!.last().toEntityOrNull()?.percentage)
    }

    @Test
    fun androidExportMatchesDesktopInput() {
        val later = Illust(
            id = 52, title = "空", type = "manga", image_urls = ImageUrls(medium = "https://i.pximg.net/52.jpg"),
            user = User(id = 9, name = "Iris"), tags = listOf(Tag("sky")), page_count = 2,
            width = 600, height = 800, total_bookmarks = 5,
        )
        val doc = LocalBackupDocument(
            appVersion = "android", exportedAt = 100,
            preferences = PreferencesBackupSnapshot(
                appFontScale = .6f, appFontFollowsSystem = false, readerFontSize = 30f, readerLineSpacing = 2f,
                mutedTags = listOf("cloud"), blockedUsers = listOf("77|Artist"),
            ),
            browseHistory = listOf(BrowseHistoryEntity(
                targetType = "illust", targetId = 41, title = "海", viewedAt = 10,
                payloadJson = """{"id":41,"title":"海","width":720,"height":960,"bookmarks":7,"pageCount":1}""",
            ).toBackupItem()),
            readLater = listOf(ReadLaterEntity(
                targetType = "illust", targetId = 52, title = "空", addedAt = 20, payloadJson = Gson().toJson(later),
            ).toBackupItem()),
            searchHistory = listOf(SearchHistoryEntity(keyword = "山", searchedAt = 30).toBackupItem()),
            readingProgress = listOf(ReadingProgressEntity(
                novelId = 63, seriesId = 3, chapterOrder = 4, charOffset = 700, percentage = 60, updatedAt = 40,
            ).toBackupItem()),
        )
        assertEquals(JsonParser.parseString(fixture("android")), JsonParser.parseString(BackupCodec.encode(doc)))
    }

    @Test
    fun desktopExportRestoresCardGeometryAndOnlinePosition() {
        val doc = BackupCodec.decode(fixture("desktop"))
        val prefs = requireNotNull(doc.preferences)
        assertEquals(.6f, prefs.appFontScale)
        assertEquals(30f, prefs.readerFontSize)
        assertEquals(2f, prefs.readerLineSpacing)
        val history = doc.browseHistory!!.single().toEntityOrNull()!!
        val art = StoredPayload(history.targetId, history.title, history.coverUrl, history.payloadJson).image()
        assertEquals(720 to 960, art.width to art.height)
        val row = doc.readLater!!.single().toEntityOrNull()!!
        val later = StoredPayload(row.targetId, row.title, row.coverUrl, row.payloadJson).image(Gson())
        assertEquals(600 to 800, later.width to later.height)
        assertEquals("manga", later.type)
        assertEquals(2, later.page_count)
        assertEquals("Iris", later.user?.name)
        assertEquals("sky", later.tags?.single()?.name)
        assertEquals("https://i.pximg.net/52.jpg", later.image_urls?.medium)
        assertEquals("山", doc.searchHistory!!.single().toEntityOrNull()!!.keyword)
        val position = doc.readingProgress!!.single().toEntityOrNull()!!
        assertEquals("", position.sourceKey)
        assertEquals(700, position.charOffset)
        assertEquals(3L to 4, position.seriesId to position.chapterOrder)
    }

    @Test
    fun legacyRowsCannotDisplaceNewerOrEqualCards() {
        val doc = BackupCodec.decode(fixture("legacy"))
        assertNull(doc.preferences?.appFontScale)
        val history = doc.browseHistory!!.mapNotNull { it.toEntityOrNull() }
        val changed = history.newerRecords(mapOf(("illust" to 41L) to 10L), { it.targetType to it.targetId }, { it.viewedAt })
        assertEquals("new", changed.single().title)
        assertEquals(0L, doc.readLater!!.single().toEntityOrNull()!!.addedAt)
        assertEquals("山", doc.searchHistory!!.mapNotNull { it.toEntityOrNull() }.single().keyword)
        assertEquals(39L, doc.readingProgress!!.single().toEntityOrNull()!!.updatedAt)
    }

    @Test
    fun credentialsFromOlderPreferencesAreNeverReexported() {
        val old = BackupCodec.decode(fixture("credentials"))
        assertEquals("fake-secret", old.preferences?.saucenaoApiKey)
        val exported = BackupCodec.encode(old)
        assertFalse(exported.contains("fake-"))
        assertFalse(exported.contains("saucenaoApiKey"))
        assertEquals("ja", BackupCodec.decode(exported).preferences?.appLanguage)
    }

    @Test
    fun desktopCardsKeepFilterMetadataButDropAccountState() {
        val payload = """{"kind":"ILLUST","id":41,"authorId":9,"authorName":"Iris","tags":["sky",null],
            "isR18":true,"isAi":true,"serverMuted":true,"isFavorite":true,"isBookmarked":true}"""
        val art = StoredPayload(41, "海", null, payload).image(includeAccountState = false)
        assertTrue(art.isR18() && art.isAi() && art.is_muted == true)
        assertEquals(9L, art.user?.id)
        assertEquals("sky", art.tags?.single()?.name)
        assertNull(art.is_bookmarked)
        val book = StoredPayload(41, "海", null, payload).novel(includeAccountState = false)
        assertTrue(book.isR18 && book.isAi && book.serverMuted)
        assertEquals(listOf("sky"), book.tags)
        assertFalse(book.isFavorite)
    }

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
