package com.pixiv.reader.core.database

import android.util.Log
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadListDeviceTest {
    @Test fun queueWindowsAndListAliasesChooseTheSameFullKeys() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val rows = listOf("pending", "queued", "running", "downloading", "cancelled", "failed", "done", "unknown")
                .mapIndexed { id, state -> DownloadEntryEntity(42, "illust", scopeKey = "page:$id", status = state) }
            for (row in rows) db.downloadEntryDao().upsert(row)
            for (priority in 0..2) {
                val expected = rows.filter { com.pixiv.reader.core.database.entity.DownloadStatus.from(it.status).priority == priority }
                val actual = db.downloadListDao().page(listOf("illust"), "", priority, 60)
                assertEquals(expected.toSet(), actual.toSet())
            }
            assertEquals(null, db.downloadEntryDao().terminalStatus("illust", 42, "", "page:4"))
        } finally {
            db.close()
        }
    }

    @Test fun novelStatusWindowMatchesSingleSeriesAndLegacySelections() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val entries = db.downloadEntryDao()
            val base = DownloadEntryEntity(7, "novel", format = "EPUB", status = "downloading", payloadJson = "{}")
            val legacy = """{"chapterIds":[9,11]}"""
            entries.upsert(base)
            entries.upsert(base.copy(targetId = 8, seriesId = 7, scopeKey = "series"))
            entries.upsert(base.copy(targetId = 8, seriesId = 7, scopeKey = "partial", status = "failed", payloadJson = legacy))
            entries.upsert(base.copy(targetId = 9, seriesId = 8, scopeKey = "series"))
            entries.upsert(base.copy(format = "TXT", status = "done"))
            val rows = db.downloadListDao().observeNovelExports(7, 7).first()
            assertEquals(setOf("", "series", "partial"), rows.map { it.scopeKey }.toSet())
            assertEquals(listOf(legacy), rows.mapNotNull { it.legacySelection })
            assertEquals("failed", rows.single { it.scopeKey == "partial" }.status)
            assertEquals(1, db.downloadListDao().observeNovelExports(7, null).first().size)
            assertEquals(2, db.downloadListDao().observeNovelExports(null, 7).first().size)
        } finally {
            db.close()
        }
    }

    @Test fun publishedBatchItemAndCountersRecoverTogetherAndRejectLateWrites() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val dao = db.batchDownloadDao()
            val id = dao.insertBatchIgnore(BatchDownloadEntity(
                ownerAccountId = 7, targetUserId = 8, targetUserName = "A", activeLockKey = "7:8", configJson = "{}",
            ))
            val book = BatchDownloadItemEntity(batchId = id, orderIndex = 0, artifactKey = "novel:1:TXT:",
                targetType = "novel", targetId = 1, format = "TXT")
            assertTrue(dao.appendScannedPageIfGeneration(id, 1, listOf(book), "done", null, 0))
            assertTrue(dao.startPhaseIfGeneration(id, 1, "running"))
            val item = checkNotNull(dao.getNextPendingItem(id))
            assertTrue(dao.startItemIfGeneration(id, 1, item))
            val entry = DownloadEntryEntity(1, "novel", status = "done", progress = 100, localPath = "test", format = "TXT")
            assertFalse(dao.publishItem(item, 2, 1, entry))
            assertEquals(null, db.downloadEntryDao().get("novel", 1, "TXT"))
            assertTrue(dao.publishItem(item, 1, 1, entry))
            assertFalse(dao.publishItem(item, 1, 2, entry.copy(localPath = "late")))
            assertTrue(dao.startPhaseIfGeneration(id, 1, "running"))
            assertEquals(null, dao.getNextPendingItem(id))
            assertEquals(1, dao.getBatch(id)?.completedCount)
            assertEquals(entry, db.downloadEntryDao().get("novel", 1, "TXT"))
        } finally {
            db.close()
        }
    }

    @Test fun scopedImageProgressAndRemovalLeaveOtherPagesAndWholeRecordIntact() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val entries = db.downloadEntryDao()
            val scopes = listOf("", "page:0", "page:1")
            scopes.forEachIndexed { index, scope ->
                entries.upsert(DownloadEntryEntity(18, "illust", status = "downloading", scopeKey = scope, pageCount = 3))
                entries.updateProgress("illust", 18, "", 7 + index, scope)
            }
            assertEquals(listOf(7, 8, 9), scopes.map { entries.get("illust", 18, "", it)?.progress })
            assertEquals(1, entries.deleteIfUnowned("illust", 18, "", "page:0"))
            assertEquals(setOf("", "page:1"), entries.fileRefs("illust", 18).map { it.scopeKey }.toSet())
            assertEquals(listOf(7, null, 9), scopes.map { entries.get("illust", 18, "", it)?.progress })
        } finally {
            db.close()
        }
    }

    @Test
    fun batchCountersIgnoreRetriesAndLateOutcomes() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val dao = db.batchDownloadDao()
            val batch = BatchDownloadEntity(
                ownerAccountId = 1, targetUserId = 2, targetUserName = "A", activeLockKey = "1:2", configJson = "{}",
            )
            val id = dao.insertBatchIgnore(batch)
            val items = (1..3).map {
                BatchDownloadItemEntity(
                    batchId = id, orderIndex = it, artifactKey = "illust:$it", targetType = "illust", targetId = it.toLong(),
                )
            }
            assertTrue(dao.appendScannedPageIfGeneration(id, 1, items + items, "done", null, 3))
            assertEquals(3, dao.artifactKeys(id).size)
            assertTrue(dao.startPhaseIfGeneration(id, 1, "running"))
            val first = checkNotNull(dao.getNextPendingItem(id))
            assertTrue(dao.startItemIfGeneration(id, 1, first))
            assertFalse(dao.startItemIfGeneration(id, 1, first))
            assertTrue(dao.recordItemOutcomeIfGeneration(id, 1, first, "pending", 1, null))
            assertTrue(dao.startItemIfGeneration(id, 1, checkNotNull(dao.getNextPendingItem(id))))
            assertTrue(dao.recordItemOutcomeIfGeneration(id, 1, first, "done", 2, null))
            assertFalse(dao.recordItemOutcomeIfGeneration(id, 1, first, "failed", 2, "late"))
            assertFalse(dao.startItemIfGeneration(id, 1, first))
            val second = checkNotNull(dao.getNextPendingItem(id))
            assertTrue(dao.recordItemOutcomeIfGeneration(id, 1, second, "skipped", 0, null))
            val third = checkNotNull(dao.getNextPendingItem(id))
            assertTrue(dao.recordItemOutcomeIfGeneration(id, 1, third, "failed", 1, "busy"))
            val progress = checkNotNull(dao.getBatch(id))
            assertEquals(3, progress.discoveredCount)
            assertEquals(1, progress.completedCount)
            assertEquals(1, progress.skippedCount)
            assertEquals(1, progress.failedCount)
            assertTrue(dao.markBatchTerminalIfGeneration(id, 1, "partial_failed", null))
            assertEquals(2, dao.prepareResumeOrRetry(id, 1, "queued"))
            assertFalse(dao.recordItemOutcomeIfGeneration(id, 1, third, "failed", 2, null))
            assertTrue(dao.recordItemOutcomeIfGeneration(id, 2, third, "done", 2, null))
            assertTrue(dao.markBatchTerminalIfGeneration(id, 2, "done", null))
            val finished = checkNotNull(dao.getBatch(id))
            assertEquals(3, finished.processedCount)
            assertEquals(2, finished.completedCount)
            assertEquals(0, finished.failedCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun notificationWindowIncludesOlderUnsentSummariesAndActiveTasks() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val dao = db.batchDownloadDao()
            val batch = BatchDownloadEntity(
                ownerAccountId = 1, targetUserId = 2, targetUserName = "A", configJson = "{}", updatedAt = 1,
            )
            val running = dao.insertBatchIgnore(batch.copy(activeLockKey = "1:2"))
            val unsent = dao.insertBatchIgnore(batch.copy(status = "failed"))
            repeat(25) { dao.insertBatchIgnore(batch.copy(status = "done", notifiedGeneration = 1, updatedAt = 2L + it)) }
            val initial = dao.observeNotificationBatches().first()
            assertEquals(12, initial.size)
            assertTrue(initial.any { it.id == unsent })
            assertTrue(initial.any { it.id == running })
            dao.markGenerationNotified(unsent, 1)
            assertFalse(dao.observeNotificationBatches().first().any { it.id == unsent })
        } finally {
            db.close()
        }
    }

    @Test
    fun rollbackAndFailureRetireProgressWithoutChangingOtherScopes() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val dao = db.downloadEntryDao()
            val entry = DownloadEntryEntity(
                7, "novel", status = "downloading", format = "EPUB", localPath = "old", activeBatchId = 1L,
            )
            dao.upsert(entry)
            dao.upsert(entry.copy(scopeKey = "series", localPath = null, activeBatchId = 2L))
            dao.updateProgress("novel", 7, "EPUB", 70, "", 1)
            dao.updateProgress("novel", 7, "EPUB", 43, "series", 2)
            dao.discardBatchWork(1)
            assertEquals(entry.copy(status = "done", progress = 100, activeBatchId = null), dao.get("novel", 7, "EPUB"))
            assertEquals(43, db.downloadListDao().observeProgress().first().single().progress)
            assertEquals(0, dao.markFailedForBatchItem("novel", 7, "EPUB", "series", 1))
            assertEquals(1, dao.markFailedForBatchItem("novel", 7, "EPUB", "series", 2))
            assertEquals(43, dao.terminalStatus("novel", 7, "EPUB", "series")?.progress)
            assertTrue(db.downloadListDao().observeProgress().first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun threeConcurrentDownloadsDoNotInvalidateTheHistoryWindow() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val entries = db.downloadEntryDao()
            val lists = db.downloadListDao()
            db.openHelper.writableDatabase.execSQL(
                """
                    WITH RECURSIVE ids(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM ids WHERE n < 10000)
                    INSERT INTO download_entry(
                        targetId, targetType, status, progress, pageCount, width, height, format,
                        wordCount, favoriteCount, scopeKey, updatedAt, payloadJson
                    )
                    SELECT n, 'illust', 'done', 100, 1, 10, 10, '', 0, 0, '', n, hex(zeroblob(512)) FROM ids
                """.trimIndent(),
            )
            val active = (1L..3L).map { id ->
                DownloadEntryEntity(10_000 + id, "illust", status = "downloading", updatedAt = id)
            }
            for (entry in active) entries.upsert(entry)
            val windows = lists.observePage(listOf("illust", "ugoira"), null, null, 61).produceIn(this)
            try {
                val first = withTimeout(10_000) { windows.receive() }
                assertEquals(61, first.size)
                assertEquals(active.asReversed(), first.take(3))
                val elapsed = measureTimeMillis {
                    coroutineScope {
                        for (entry in active) launch(Dispatchers.Default) {
                            for (progress in 1..30) {
                                entries.updateProgress("illust", entry.targetId, "", progress)
                            }
                        }
                    }
                }
                val rows = entries.observeActiveStatuses().first()
                assertEquals(listOf(30, 30, 30), rows.map { it.progress })
                assertTrue(windows.tryReceive().isFailure)
                entries.upsert(active.first().copy(status = "done", progress = 100))
                val after = withTimeout(10_000) { windows.receive() }
                assertEquals(active.asReversed().take(2), after.take(2))
                assertEquals(first[3], after[2])
                assertEquals(10_003, lists.page(listOf("illust", "ugoira"), null, null, -1).size)
                Log.i("DownloadListTest", "history=10000 writes=90 elapsedMs=$elapsed progressListRefreshes=0")
            } finally {
                windows.cancel()
            }
        } finally {
            db.close()
        }
    }
}
