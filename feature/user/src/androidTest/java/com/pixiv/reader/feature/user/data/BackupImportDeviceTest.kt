package com.pixiv.reader.feature.user.data

import android.util.Log
import androidx.core.net.toUri
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.core.datastore.UserPreferences
import java.io.File
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupImportDeviceTest {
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
