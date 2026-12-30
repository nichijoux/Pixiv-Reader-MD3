package com.pixiv.reader.feature.user.data

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.flow.first
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.InteractionVersion
import android.util.Log
import androidx.core.net.toUri
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.core.datastore.UserPreferences
import java.io.File
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupImportDeviceTest {
    @Test fun laterMenuUndoKeepsOriginalRowAndNeverDeletesANewerOne() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val dao = db.readLaterDao()
            val work = ReadLaterEntity(targetType = "illust", targetId = 42, title = "原快照", addedAt = 15,
                payloadJson = """{"id":42,"width":480,"height":960}""")
            val original = requireNotNull(dao.change(work, true))
            assertNull(dao.change(work, true))
            val removed = requireNotNull(dao.change(work.copy(title = "菜单"), false))
            dao.undoChange(removed, added = false)
            assertEquals(original, dao.get("illust", 42))
            val newer = work.copy(title = "再加入", addedAt = 80)
            dao.replaceTop(newer)
            dao.undoChange(original, added = true)
            dao.undoChange(removed, added = false)
            val current = requireNotNull(dao.get("illust", 42))
            assertEquals(newer.copy(id = current.id), current)
        } finally {
            db.close()
        }
    }

    @Test fun localEditsAndRefreshRespectDataStoreState() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = UserPreferences(context)
        val actions = LocalActions({ InteractionVersion(1, Unit) }, preferences::editFilters)
        val author = FilterTarget.Author(976421L, "示例|作者")
        val tag = FilterTarget.Tag("Test-Blue-42")
        try {
            actions.filter(author, true)
            val deleted = requireNotNull(actions.filter(FilterTarget.Author(976421L), false))
            actions.filter(tag, true)
            deleted.undo()
            assertEquals("示例|作者", UserPreferences(context).blockedUsers.first()[976421L])
            val old = requireNotNull(actions.filter(FilterTarget.Tag("test-blue-42"), false))
            actions.refreshFilters()
            old.undo()
            assertTrue(preferences.currentContent().second.tags.none { it.equals(tag.label, true) })
        } finally {
            actions.filter(tag, false)
            actions.filter(author, false)
        }
    }

    @Test fun failedImportRollsBackBeforePreferencesAndRetryMergesAliasesAndProgress() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val file = File.createTempFile("rollback", ".backup", context.cacheDir)
        val prefs = UserPreferences(context)
        val before = prefs.settings.first().hideAi
        try {
            val history = db.browseHistoryDao()
            val later = db.readLaterDao()
            val progress = db.readingProgressDao()
            val manager = LocalDataBackupManager(context, prefs, db, history, later, db.searchHistoryDao(), progress)
            history.upsert(BrowseHistoryEntity(targetType = "manga", targetId = 2, title = "local", viewedAt = 12))
            later.upsert(ReadLaterEntity(targetType = "ugoira", targetId = 2, title = "local", addedAt = 2))
            progress.upsert(ReadingProgressEntity(3, charOffset = 44, updatedAt = 15))
            progress.upsert(ReadingProgressEntity(3, charOffset = 70, sourceKey = "TXT:"))
            file.writeText(BackupCodec.encode(LocalBackupDocument(
                preferences = PreferencesBackupSnapshot(hideAi = !before),
                browseHistory = listOf(BackupHistoryItem("illust", 2, "stale", viewedAt = 11)),
                readLater = listOf(BackupReadLaterItem("illust", 2, "new", addedAt = 9)),
                searchHistory = listOf(BackupSearchHistoryItem("query", 9)),
                readingProgress = listOf(700, 5).map { BackupReadingProgressItem(3, charOffset = it, updatedAt = 15) },
            )))
            val sql = db.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER fail_import BEFORE INSERT ON reading_progress BEGIN SELECT RAISE(ABORT, 'fixture'); END")
            assertTrue(manager.importFromUri(file.toUri()).isFailure)
            assertEquals("local", later.getAll().single().title)
            assertEquals(before, prefs.settings.first().hideAi)
            assertTrue(db.searchHistoryDao().getAll().isEmpty())
            assertEquals(44, progress.getByNovel(3)?.charOffset)
            sql.execSQL("DROP TRIGGER fail_import")
            repeat(2) { manager.importFromUri(file.toUri()).getOrThrow() }
            assertEquals("local", history.getAll().single().title)
            assertEquals("new", later.getAll().single().title)
            assertEquals(!before, prefs.settings.first().hideAi)
            assertEquals("query", db.searchHistoryDao().getAll().single().keyword)
            assertEquals(5, progress.getByNovel(3)?.charOffset)
            assertEquals(70, progress.getByNovel(3, "TXT:")?.charOffset)
        } finally {
            db.close()
            file.delete()
            prefs.saveSettings(PreferencesBackupSnapshot(hideAi = before))
        }
    }

    @Test
    fun largeImportKeepsNewerLocalRowsAndDeduplicatesRepeatedImports() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val file = File.createTempFile("history-test", ".backup", context.cacheDir)
        try {
            val history = db.browseHistoryDao()
            val search = db.searchHistoryDao()
            val later = db.readLaterDao()
            val manager = LocalDataBackupManager(
                context, UserPreferences(context), db, history, later, search, db.readingProgressDao(),
            )
            val ids = 1L..1500L
            history.upsertAll(ids.map { BrowseHistoryEntity(targetType = "novel", targetId = it, viewedAt = 1) })
            history.replaceTop(BrowseHistoryEntity(targetType = "novel", targetId = 1, title = "local", viewedAt = 3))
            history.upsert(BrowseHistoryEntity(targetType = "illust", targetId = 2, viewedAt = 1))
            search.upsertAll(ids.map { SearchHistoryEntity(keyword = "query$it", searchedAt = 1) })
            search.replaceTop(SearchHistoryEntity(keyword = "query1", searchedAt = 3))
            later.upsert(ReadLaterEntity(targetType = "novel", targetId = 1, title = "local", addedAt = 2))
            val doc = LocalBackupDocument(
                browseHistory = ids.map { BackupHistoryItem("novel", it, "backup", viewedAt = 2) } +
                    BackupHistoryItem("novel", 2, "latest", viewedAt = 4),
                searchHistory = ids.map { BackupSearchHistoryItem("query$it", 2) },
                readLater = ids.map { BackupReadLaterItem("novel", it, "backup", addedAt = 2) },
            )
            file.writeText(BackupCodec.encode(doc))
            val elapsed = measureTimeMillis { manager.importFromUri(file.toUri()).getOrThrow() }
            Log.i("BackupImportTest", "rows=4501 importMs=$elapsed")
            manager.importFromUri(file.toUri()).getOrThrow()
            assertEquals("local", history.get("novel", 1)?.title)
            assertEquals("latest", history.get("novel", 2)?.title)
            assertEquals(1L, history.get("illust", 2)?.viewedAt)
            assertEquals(1501, history.getAll().size)
            val searches = search.getAll()
            assertEquals(1500, searches.size)
            assertEquals(3L, searches.single { it.keyword == "query1" }.searchedAt)
            assertEquals(2L, searches.single { it.keyword == "query2" }.searchedAt)
            assertEquals(1500, later.getAll().size)
            assertEquals("local", later.get("novel", 1)?.title)
        } finally {
            file.delete()
            db.close()
        }
    }
}
