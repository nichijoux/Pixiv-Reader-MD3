package com.pixiv.reader.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadListDao
import com.pixiv.reader.core.database.dao.FeedSnapshotDao
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.dao.SearchHistoryDao
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadProgressEntity
import com.pixiv.reader.core.database.entity.FeedSnapshotEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity

/**
 * 迁移链 [MIGRATION_1_2]～[MIGRATION_9_10] 全部保留并在 DatabaseModule 注册；
 * 后续增改表/列须升 version 并接续写 Migration，列定义须与实体逐列一致供 Room 启动校验。
 */
@Database(
    entities = [
        ReadingProgressEntity::class,
        BrowseHistoryEntity::class,
        DownloadEntryEntity::class,
        DownloadProgressEntity::class,
        SearchHistoryEntity::class,
        ReadLaterEntity::class,
        FeedSnapshotEntity::class,
        BatchDownloadEntity::class,
        BatchDownloadItemEntity::class,
    ],
    version = 10,
    exportSchema = true,
)
abstract class PixivDatabase : RoomDatabase() {
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun browseHistoryDao(): BrowseHistoryDao
    abstract fun downloadEntryDao(): DownloadEntryDao
    abstract fun downloadListDao(): DownloadListDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun readLaterDao(): ReadLaterDao
    abstract fun feedSnapshotDao(): FeedSnapshotDao
    abstract fun batchDownloadDao(): BatchDownloadDao

    companion object {
        val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX index_browse_history_targetType_viewedAt ON browse_history(targetType, viewedAt)")
                db.execSQL("CREATE INDEX index_browse_history_targetType_targetId ON browse_history(targetType, targetId)")
                db.execSQL("CREATE INDEX index_search_history_searchedAt ON search_history(searchedAt)")
                db.execSQL("CREATE INDEX index_search_history_keyword ON search_history(keyword)")
                db.execSQL(
                    "CREATE INDEX index_download_entry_activeBatchId_status_updatedAt " +
                        "ON download_entry(activeBatchId, status, updatedAt)",
                )
                db.execSQL("CREATE INDEX index_batch_download_updatedAt ON batch_download(updatedAt)")
                db.execSQL(
                    "CREATE INDEX index_batch_download_ownerAccountId_dismissed " +
                        "ON batch_download(ownerAccountId, dismissed)",
                )
                db.execSQL(
                    "CREATE INDEX index_download_entry_targetType_format_status_updatedAt " +
                        "ON download_entry(targetType, format, status, updatedAt)",
                )
                db.execSQL(
                    """
                    CREATE TABLE download_progress (
                        targetType TEXT NOT NULL, targetId INTEGER NOT NULL,
                        format TEXT NOT NULL, scopeKey TEXT NOT NULL, progress INTEGER NOT NULL,
                        PRIMARY KEY(targetType, targetId, format, scopeKey),
                        FOREIGN KEY(targetType, targetId, format, scopeKey)
                            REFERENCES download_entry(targetType, targetId, format, scopeKey) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE reading_progress_new (
                        novelId INTEGER NOT NULL,
                        seriesId INTEGER NOT NULL,
                        title TEXT,
                        coverUrl TEXT,
                        chapterOrder INTEGER NOT NULL,
                        charOffset INTEGER NOT NULL,
                        percentage INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        sourceKey TEXT NOT NULL,
                        PRIMARY KEY(novelId, sourceKey)
                    )
                    """.trimIndent(),
                )
                // 旧记录只有作品 ID，无法追溯其正文来源，保留在原在线键下。
                db.execSQL(
                    """
                    INSERT INTO reading_progress_new
                    (novelId, seriesId, title, coverUrl, chapterOrder, charOffset, percentage, updatedAt, sourceKey)
                    SELECT novelId, seriesId, title, coverUrl, chapterOrder, charOffset, percentage, updatedAt, ''
                    FROM reading_progress
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE reading_progress")
                db.execSQL("ALTER TABLE reading_progress_new RENAME TO reading_progress")
            }
        }

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_entry ADD COLUMN payloadJson TEXT")
            }
        }

        /** SQLite 无法 ALTER 主键，重建表搬迁数据并将旧行 scopeKey 统一回填 `''`（单本语义）。 */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE download_entry_new (
                        targetId INTEGER NOT NULL,
                        targetType TEXT NOT NULL,
                        title TEXT,
                        coverUrl TEXT,
                        localPath TEXT,
                        status TEXT NOT NULL,
                        progress INTEGER NOT NULL,
                        pageCount INTEGER NOT NULL,
                        width INTEGER NOT NULL,
                        height INTEGER NOT NULL,
                        seriesId INTEGER,
                        format TEXT NOT NULL,
                        authorName TEXT,
                        authorAvatarUrl TEXT,
                        wordCount INTEGER NOT NULL,
                        favoriteCount INTEGER NOT NULL,
                        publishDate TEXT,
                        seriesTitle TEXT,
                        payloadJson TEXT,
                        scopeKey TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(targetType, targetId, format, scopeKey)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO download_entry_new (
                        targetId, targetType, title, coverUrl, localPath, status, progress,
                        pageCount, width, height, seriesId, format, authorName, authorAvatarUrl,
                        wordCount, favoriteCount, publishDate, seriesTitle, payloadJson,
                        scopeKey, updatedAt
                    )
                    SELECT
                        targetId, targetType, title, coverUrl, localPath, status, progress,
                        pageCount, width, height, seriesId, format, authorName, authorAvatarUrl,
                        wordCount, favoriteCount, publishDate, seriesTitle, payloadJson,
                        '', updatedAt
                    FROM download_entry
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE download_entry")
                db.execSQL("ALTER TABLE download_entry_new RENAME TO download_entry")
            }
        }

        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE read_later (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        targetType TEXT NOT NULL,
                        targetId INTEGER NOT NULL,
                        title TEXT,
                        coverUrl TEXT,
                        payloadJson TEXT,
                        addedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX index_read_later_targetType_targetId ON read_later (targetType, targetId)",
                )
            }
        }

        /** pending_action 已于 v7 删除，此处保留以保证 v4 旧库迁移链不断裂。 */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE pending_action (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        family TEXT NOT NULL,
                        targetId INTEGER NOT NULL,
                        targetState INTEGER NOT NULL,
                        paramsJson TEXT,
                        payloadJson TEXT,
                        attempts INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX index_pending_action_family_targetId ON pending_action (family, targetId)",
                )
            }
        }

        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE feed_snapshot (
                        feedKey TEXT NOT NULL PRIMARY KEY,
                        payloadJson TEXT NOT NULL,
                        nextUrl TEXT,
                        savedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        /** 离线操作队列下线，移除 v5 引入的 pending_action 表。 */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS pending_action")
            }
        }

        /** 批量下载双表（batch_download / batch_download_item）与 download_entry 在途归属/作者列。 */
        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_entry ADD COLUMN activeBatchId INTEGER")
                db.execSQL("ALTER TABLE download_entry ADD COLUMN authorId INTEGER")
                db.execSQL(
                    """
                    CREATE TABLE batch_download (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        ownerAccountId INTEGER NOT NULL,
                        targetUserId INTEGER NOT NULL,
                        targetUserName TEXT NOT NULL,
                        targetUserAvatarUrl TEXT,
                        activeLockKey TEXT,
                        configJson TEXT NOT NULL,
                        status TEXT NOT NULL,
                        workId TEXT,
                        scanPhase TEXT NOT NULL,
                        scanNextUrl TEXT,
                        scanCollectedInPhase INTEGER NOT NULL,
                        discoveredCount INTEGER NOT NULL,
                        completedCount INTEGER NOT NULL,
                        skippedCount INTEGER NOT NULL,
                        failedCount INTEGER NOT NULL,
                        currentItemTitle TEXT,
                        lastErrorCode TEXT,
                        nextRetryAt INTEGER,
                        runGeneration INTEGER NOT NULL,
                        continuationCount INTEGER NOT NULL,
                        notifiedGeneration INTEGER NOT NULL,
                        dismissed INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX index_batch_download_activeLockKey ON batch_download (activeLockKey)",
                )
                db.execSQL(
                    """
                    CREATE TABLE batch_download_item (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        batchId INTEGER NOT NULL,
                        orderIndex INTEGER NOT NULL,
                        artifactKey TEXT NOT NULL,
                        targetType TEXT NOT NULL,
                        targetId INTEGER NOT NULL,
                        format TEXT NOT NULL,
                        scopeKey TEXT NOT NULL,
                        title TEXT NOT NULL,
                        expectedPageCount INTEGER NOT NULL,
                        metaJson TEXT,
                        status TEXT NOT NULL,
                        attemptCount INTEGER NOT NULL,
                        lastError TEXT,
                        updatedAt INTEGER NOT NULL,
                        FOREIGN KEY(batchId) REFERENCES batch_download(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX index_batch_download_item_batchId_artifactKey ON batch_download_item (batchId, artifactKey)",
                )
                db.execSQL(
                    "CREATE INDEX index_batch_download_item_batchId_status_orderIndex ON batch_download_item (batchId, status, orderIndex)",
                )
            }
        }
    }
}
