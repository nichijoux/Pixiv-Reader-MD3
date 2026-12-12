package com.pixiv.reader.core.database

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.database.di.DatabaseModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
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
                assertEquals(9, db.version)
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
