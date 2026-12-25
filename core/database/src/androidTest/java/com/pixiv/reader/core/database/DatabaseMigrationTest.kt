package com.pixiv.reader.core.database

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.Room
import com.pixiv.reader.core.database.di.DatabaseModule
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    @Test
    fun migrateVersionNinePreservesActiveDownloadsAndHistory() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "migration-v9-test.db"
        val schema = instrumentation.context.assets.open("${PixivDatabase::class.java.name}/9.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                val tables = schema.getJSONArray("entities")
                for (i in 0 until tables.length()) {
                    val table = tables.getJSONObject(i)
                    val tableName = table.getString("tableName")
                    fun create(item: JSONObject) {
                        db.execSQL(item.getString("createSql").replace("\${TABLE_NAME}", tableName))
                    }
                    create(table)
                    val indices = table.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) create(indices.getJSONObject(j))
                }
                db.execSQL(
                    """INSERT INTO download_entry(
                        targetId, targetType, status, progress, pageCount, width, height,
                        format, wordCount, favoriteCount, scopeKey, updatedAt, payloadJson
                    ) VALUES (7, 'novel', 'downloading', 37, 3, 0, 0, 'EPUB', 9, 0, 'series', 42, '{}')""",
                )
                db.execSQL("INSERT INTO browse_history(targetType,targetId,viewedAt) VALUES ('novel',7,42)")
                db.execSQL("INSERT INTO search_history(keyword,searchedAt) VALUES ('query',42)")
                db.version = schema.getInt("version")
            }
            val room = DatabaseModule.open(context, name)
            try {
                val entries = room.downloadEntryDao()
                val old = checkNotNull(entries.get("novel", 7, "EPUB", "series"))
                assertEquals(37, old.progress)
                assertEquals("{}", old.payloadJson)
                assertEquals(42L, room.browseHistoryDao().get("novel", 7)?.viewedAt)
                assertEquals("query", room.searchHistoryDao().observeRecent().first().single().keyword)
                entries.updateProgress("novel", 7, "EPUB", 61, "series")
                assertEquals(old.copy(progress = 61), entries.get("novel", 7, "EPUB", "series"))
                assertEquals(61, entries.observeActiveStatuses().first().single().progress)
                room.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            } finally {
                room.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun liveProgressIsScopedAndCannotReviveAnOldTask() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val entries = db.downloadEntryDao()
            val entry = DownloadEntryEntity(
                11, "novel", format = "TXT", status = "downloading", updatedAt = 20, payloadJson = "snapshot",
            )
            val series = entry.copy(scopeKey = "series", activeBatchId = 9L)
            entries.upsert(entry)
            entries.upsert(series)
            entries.updateProgress("novel", 11, "TXT", 25)
            entries.updateProgress("novel", 11, "TXT", 42, "series", 9L)
            entries.updateProgress("novel", 11, "TXT", 99, "series", 8L)
            assertEquals(25, entries.observeActiveStatuses().first().single().progress)
            assertEquals(2, db.downloadListDao().observeProgress().first().size)
            assertEquals(series.copy(progress = 42), entries.get("novel", 11, "TXT", "series"))
            val page = db.downloadListDao().page(listOf("novel"), null, null, 10)
            assertEquals(listOf(series, entry), page)
            entries.upsert(entry.copy(status = "done", progress = 100))
            entries.updateProgress("novel", 11, "TXT", 91)
            assertEquals(100, entries.terminalStatus("novel", 11, "TXT", "")?.progress)
            entries.upsert(entry)
            assertEquals(0, entries.get("novel", 11, "TXT")?.progress)
            entries.delete(series)
            entries.updateProgress("novel", 11, "TXT", 91, "series", 9L)
            db.openHelper.writableDatabase.query("SELECT * FROM download_progress").use { assertFalse(it.moveToFirst()) }
        } finally {
            db.close()
        }
    }

    @Test
    fun pagedDownloadsKeepPriorityFormatAndStableTies() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val lists = db.downloadListDao()
            val images = listOf("illust", "ugoira")
            val rows = listOf(
                DownloadEntryEntity(1, "illust", status = "done", updatedAt = 300),
                DownloadEntryEntity(2, "illust", status = "failed", updatedAt = 200),
                DownloadEntryEntity(3, "illust", status = "downloading", updatedAt = 100),
                DownloadEntryEntity(4, "ugoira", status = "pending", format = "MP4", updatedAt = 100),
                DownloadEntryEntity(5, "novel", status = "done", format = "TXT", updatedAt = 400),
            )
            for (entry in rows) db.downloadEntryDao().upsert(entry)
            assertEquals(listOf(rows[3], rows[2]), lists.observePage(images, null, null, 2).first())
            assertEquals(listOf(rows[1], rows[0]), lists.page(images, null, null, 2, 2))
            assertEquals(listOf(rows[3]), lists.page(images, "MP4", 0, 10))
            assertEquals(listOf(rows[1]), lists.page(images, "", 1, 10))
            assertEquals(listOf(rows[0]), lists.page(images, null, 2, 10))
            assertEquals(4, lists.page(images, null, null, -1).size)
            assertEquals(setOf("", "MP4", "TXT"), lists.observeFormats().first().map { it.format }.toSet())
        } finally {
            db.close()
        }
    }

    @Test
    fun olderImageKindsShareAVisitButKeepTheirPayloadAndOtherCategories() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val history = db.browseHistoryDao()
            val manga = BrowseHistoryEntity(targetType = "manga", targetId = 4, payloadJson = "old", viewedAt = 9)
            history.upsertAll(listOf(manga, manga.copy(targetType = "novel"), manga.copy(targetType = "ugoira", viewedAt = 2)))
            assertEquals("old", history.observeByType("illust").first().single().payloadJson)
            val snapshot = history.takeByType("illust")
            assertEquals(listOf("novel"), history.getAll().map { it.targetType })
            history.replaceTop(manga.copy(targetType = "illust", viewedAt = 1, payloadJson = "revisited"))
            history.restoreRemoved(snapshot)
            assertEquals("revisited", history.get("manga", 4)?.payloadJson)
            assertEquals(2, history.getAll().size)
            val later = db.readLaterDao()
            val row = ReadLaterEntity(targetType = "manga", targetId = 4, payloadJson = "old", addedAt = 9)
            later.upsert(row)
            val updated = row.copy(targetType = "illust", payloadJson = "new", addedAt = 1)
            assertEquals(null, later.change(updated, enabled = true))
            val removed = requireNotNull(later.change(updated, enabled = false))
            later.replaceTop(updated)
            later.undoChange(removed, added = false)
            assertEquals("new", later.observeByType("illust").first().single().payloadJson)
            assertEquals(1, later.getAll().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun undoKeepsNewVisitsAndDeduplicatesOldRows() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val history = db.browseHistoryDao()
            val old = BrowseHistoryEntity(targetType = "novel", targetId = 1, title = "old", viewedAt = 10)
            history.upsertAll(listOf(old, old.copy(title = "last"), old.copy(targetId = 2), old.copy(targetType = "illust")))
            val snapshot = history.takeByType("novel")
            assertTrue(history.getByType("novel").isEmpty())
            history.replaceTop(old.copy(targetId = 2, title = "new", viewedAt = 20))
            history.restoreRemoved(snapshot)
            history.restoreRemoved(listOf(old))
            assertEquals(listOf("new", "last"), history.observeByType("novel").first().map { it.title })
            assertEquals("old", history.get("illust", 1)?.title)
            val search = db.searchHistoryDao()
            val query = SearchHistoryEntity(keyword = "first", searchedAt = 10)
            search.replaceTop(query)
            search.replaceTop(query.copy(keyword = "second"))
            search.replaceTop(query)
            assertEquals(listOf("first", "second"), search.observeRecent().first().map { it.keyword })
            search.replaceTop(query.copy(keyword = "  first  "))
            search.replaceTop(query.copy(keyword = "  "))
            assertEquals(listOf("first", "second"), search.observeRecent().first().map { it.keyword })
            val removedQueries = search.takeAll()
            search.replaceTop(query.copy(searchedAt = 30))
            search.restoreRemoved(removedQueries)
            search.restoreRemoved(listOf(query))
            assertEquals(listOf(30L, 10L), search.observeRecent().first().map { it.searchedAt })

            val later = db.readLaterDao()
            val book = ReadLaterEntity(targetType = "novel", targetId = 1, title = "old")
            later.upsertAll(listOf(book, book.copy(targetId = 2)))
            val removedBooks = later.takeByType("novel")
            later.replaceTop(book.copy(title = "new"))
            later.restoreRemoved(removedBooks)
            assertEquals(2, later.getByType("novel").size)
            assertEquals("new", later.get("novel", 1)?.title)
        } finally {
            db.close()
        }
    }

    @Test
    fun cancelledGenerationCannotReclaimLockOrLeaveStaleEntries() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val batches = db.batchDownloadDao()
            val entries = db.downloadEntryDao()
            val batch = BatchDownloadEntity(
                ownerAccountId = 1, targetUserId = 2, targetUserName = "author",
                activeLockKey = "1:2", configJson = "{}",
            )
            val old = batches.insertBatchIgnore(batch)
            val item = BatchDownloadItemEntity(
                batchId = old, orderIndex = 0, artifactKey = "illust:3", targetType = "illust", targetId = 3,
            )
            batches.insertItemsIgnore(listOf(item))
            val saved = checkNotNull(batches.getNextPendingItem(old))
            assertTrue(batches.startPhaseIfGeneration(old, 1, BatchDownloadEntity.STATUS_RUNNING))
            assertTrue(batches.markBatchCancelledIfActive(old))
            val next = batches.insertBatchIgnore(batch)
            assertTrue(next > old)
            assertFalse(batches.startPhaseIfGeneration(old, 1, BatchDownloadEntity.STATUS_SCANNING))
            assertFalse(batches.startItemIfGeneration(old, 1, saved))
            assertEquals(next, batches.getActiveByLockKey("1:2")?.id)

            val stale = DownloadEntryEntity(3, "illust", status = "downloading", activeBatchId = old)
            entries.upsert(stale)
            entries.upsert(stale.copy(targetId = 4, activeBatchId = next))
            entries.upsert(stale.copy(targetType = "novel", localPath = "book.epub"))
            entries.discardOrphanWork()
            assertEquals(null, entries.get("illust", 3))
            assertEquals(next, entries.get("illust", 4)?.activeBatchId)
            assertEquals("done", entries.get("novel", 3)?.status)
            assertTrue(entries.orphanBatchIds().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun migrateFromVersionOneThroughProductionBuilder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-v1-test.db"
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                // c43838e8 归一化后的 v1 未导出 schema，按该版本的四个实体创建旧库。
                db.execSQL("""CREATE TABLE reading_progress (
                    novelId INTEGER NOT NULL PRIMARY KEY, seriesId INTEGER NOT NULL, title TEXT,
                    coverUrl TEXT, chapterOrder INTEGER NOT NULL, charOffset INTEGER NOT NULL,
                    percentage INTEGER NOT NULL, updatedAt INTEGER NOT NULL)""")
                db.execSQL("""CREATE TABLE download_entry (
                    targetId INTEGER NOT NULL, targetType TEXT NOT NULL, title TEXT, coverUrl TEXT,
                    localPath TEXT, status TEXT NOT NULL, progress INTEGER NOT NULL,
                    pageCount INTEGER NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL,
                    seriesId INTEGER, format TEXT NOT NULL, authorName TEXT, authorAvatarUrl TEXT,
                    wordCount INTEGER NOT NULL, favoriteCount INTEGER NOT NULL, publishDate TEXT,
                    seriesTitle TEXT, updatedAt INTEGER NOT NULL,
                    PRIMARY KEY(targetType, targetId, format))""")
                db.execSQL("""CREATE TABLE browse_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, targetType TEXT NOT NULL,
                    targetId INTEGER NOT NULL, title TEXT, coverUrl TEXT, payloadJson TEXT,
                    viewedAt INTEGER NOT NULL)""")
                db.execSQL("""CREATE TABLE search_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, keyword TEXT NOT NULL,
                    searchedAt INTEGER NOT NULL)""")
                db.execSQL("INSERT INTO reading_progress VALUES (42, 3, 'title', NULL, 2, 456, 25, 100)")
                db.execSQL("""INSERT INTO download_entry
                    (targetId, targetType, localPath, status, progress, pageCount, width, height,
                    format, wordCount, favoriteCount, updatedAt)
                    VALUES (42, 'novel', 'old.epub', 'done', 100, 0, 0, 0, 'EPUB', 42, 0, 100)""")
                db.version = 1
            }

            val room = DatabaseModule.open(context, name)
            try {
                val db = room.openHelper.writableDatabase
                assertEquals(10, db.version)
                db.query("SELECT charOffset, sourceKey FROM reading_progress WHERE novelId=42").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(456, it.getInt(0))
                    assertEquals("", it.getString(1))
                }
                db.query("SELECT localPath, scopeKey, activeBatchId FROM download_entry WHERE targetId=42 AND format='EPUB'").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("old.epub", it.getString(0))
                    assertEquals("", it.getString(1))
                    assertTrue(it.isNull(2))
                }
                db.execSQL("INSERT INTO reading_progress VALUES (42, 3, 'local', NULL, 2, 7, 1, 200, 'EPUB:')")
                db.query("SELECT count(*) FROM reading_progress WHERE novelId=42").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(2, it.getInt(0))
                }
                db.query("SELECT name FROM sqlite_master WHERE name='pending_action'").use {
                    assertFalse(it.moveToFirst())
                }
                db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            } finally {
                room.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
