package com.pixiv.reader.feature.user.data

import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.DownloadClaimRegistry
import com.pixiv.reader.core.download.DownloadStorage
import com.pixiv.reader.feature.user.state.LocalIllustViewModel
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageDeviceTest {
    @Test fun selectingASinglePageRestoresOnlyThatKeyAndNeverFallsBackToTheWholeWork() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val data = Files.createTempDirectory(context.cacheDir.toPath(), "page-test").toFile()
        val app = object : ContextWrapper(context) {
            override fun getFilesDir() = data
        }
        try {
            val dao = db.downloadEntryDao()
            val dir = File(data, "Downloads/pixiv_99").apply { mkdirs() }
            for (i in 1..3) File(dir, "p_$i.jpg").writeBytes(byteArrayOf(i.toByte()))
            val all = DownloadEntryEntity(99, "illust", pageCount = 3, status = "done", localPath = dir.path)
            dao.upsert(all)
            dao.upsert(all.copy(scopeKey = "page:1"))
            suspend fun open(key: String?): List<Int> {
                val state = SavedStateHandle(mapOf("illustId" to 99L))
                if (key != null) state["scopeKey"] = key
                val view = LocalIllustViewModel(state, app, dao)
                return withTimeout(5_000) { view.album.filterNotNull().first().pages.map { it.number } }
            }
            assertEquals(listOf(2), open("page:1"))
            assertTrue(open("page:2").isEmpty())
            assertEquals(listOf(1, 2, 3), open(null))
        } finally {
            db.close()
            data.deleteRecursively()
        }
    }

    @Test fun cancellationRechecksOwnershipAndKeepsCompletedDownloads() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val data = Files.createTempDirectory(context.cacheDir.toPath(), "cancel-test").toFile()
        val app = object : ContextWrapper(context) {
            override fun getFilesDir() = data
        }
        try {
            val dao = db.downloadEntryDao()
            val batches = db.batchDownloadDao()
            val id = batches.insertBatchIgnore(BatchDownloadEntity(
                ownerAccountId = 1, targetUserId = 2, targetUserName = "A", activeLockKey = "1:2", configJson = "{}",
            ))
            val claims = DownloadClaimRegistry()
            val manager = DownloadStorage(app, dao, batches, claims)
            fun sample(name: String) = File(data, "Downloads/$name").apply {
                parentFile!!.mkdirs()
                writeBytes(ByteArray(1024))
            }
            val partial = sample("pixiv_30/p_1.jpg.part")
            val existing = sample("pixiv_31/p_1.jpg")
            val finished = sample("pixiv_32/p_1.jpg")
            val checkpoint = sample("novels/.export_40_TXT_single/chapter_0_40.json")
            val book = sample("novels/book.txt")
            val image = DownloadEntryEntity(30, "illust", localPath = partial.parent, status = "downloading", activeBatchId = id)
            val replaced = image.copy(targetId = 31, localPath = existing.parent)
            dao.upsert(image)
            dao.upsert(replaced)
            dao.upsert(image.copy(targetId = 32, localPath = finished.parent, status = "done", progress = 100))
            dao.upsert(DownloadEntryEntity(
                40, "novel", format = "TXT", localPath = book.path, status = "downloading", activeBatchId = id,
            ))
            dao.updateProgress("illust", 30, "", 50, activeBatchId = id)
            manager.cleanCancelledBatch(id)
            assertTrue(partial.exists())
            assertTrue(batches.markBatchCancelledIfActive(id))
            val cleanup = claims.withClaim("illust:31") {
                val waiting = async { manager.cleanCancelledBatch(id) }
                dao.upsert(replaced.copy(activeBatchId = null, status = "done"))
                waiting
            }
            withTimeout(5000) { (cleanup as com.pixiv.reader.core.download.ClaimOutcome.Acquired).value.await() }
            manager.cleanCancelledBatch(id)
            assertTrue(!partial.exists() && !checkpoint.exists())
            assertTrue(existing.isFile && finished.isFile && book.isFile)
            assertEquals(null, dao.get("illust", 30))
            assertEquals("done", dao.get("novel", 40, "TXT")?.status)
            assertTrue(dao.batchEntries(id).isEmpty())
        } finally {
            data.deleteRecursively()
            db.close()
        }
    }

    @Test fun realFilesAndRoomProtectResumableAndRequeuedDownloads() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val data = Files.createTempDirectory(context.cacheDir.toPath(), "storage-test").toFile()
        val app = object : ContextWrapper(context) {
            override fun getFilesDir() = File(data, "files")
        }
        val dao = db.downloadEntryDao()
        val batches = db.batchDownloadDao()
        val claims = DownloadClaimRegistry()
        val manager = DownloadStorage(app, dao, batches, claims)
        fun sample(name: String) = File(data, name).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(1024))
        }
        val link = File(data, "files/Downloads/pixiv_98")
        val cacheLink = File(data, "cache/shortcut")
        try {
            val paused = batches.insertBatchIgnore(
                BatchDownloadEntity(
                    ownerAccountId = 1, targetUserId = 1, targetUserName = "A", activeLockKey = "1:1",
                    configJson = "{}", status = BatchDownloadEntity.STATUS_PAUSED_AUTH,
                ),
            )
            batches.insertItemsIgnore(listOf(BatchDownloadItemEntity(
                batchId = paused, orderIndex = 0, targetType = "novel", targetId = 8,
                format = "EPUB", artifactKey = "novel:8:EPUB:",
            )))
            val partial = sample("files/Downloads/novels/.export_8_EPUB_single/chapter_0_8.json")
            val gallery = sample("files/Downloads/illusts/saved.jpg")
            val image = sample("files/Downloads/pixiv_1/p_1.jpg")
            val orphan = sample("files/Downloads/pixiv_2/p_2.jpg.part")
            val page = sample("files/Downloads/pixiv_3/p_1.jpg")
            val locked = sample("files/Downloads/pixiv_4/p_1.jpg")
            val privateBook = sample("files/Downloads/novels/saved.pdf")
            val font = sample("files/fonts/custom_font_1.ttf")
            val dbFile = sample("databases/pixiv_reader.db")
            sample("databases/pixiv_reader.db-wal")
            sample("cache/ugoira/1/data.zip")
            sample("code_cache/test")
            val unrelated = sample("app_webview/p_1.jpg")
            Files.createSymbolicLink(link.toPath(), unrelated.parentFile!!.toPath())
            Files.createSymbolicLink(cacheLink.toPath(), font.parentFile!!.toPath())
            dao.upsert(DownloadEntryEntity(5, "novel", localPath = privateBook.path, format = "PDF", status = "done"))
            dao.upsert(DownloadEntryEntity(1, "illust", status = "downloading", activeBatchId = paused))
            dao.pauseBatchEntries(paused)
            assertEquals("pending", dao.batchEntries(paused).single().status)
            val scan = manager.scan()
            val usage = measureStorage(data, scan)
            assertEquals(StorageUsage(2048, 1024, 3072, 2048, 1024, 2048, 3072, cache = 1024), usage)
            assertEquals(11264L, usage.userDataTotal)
            assertEquals(12288L, usage.total)
            assertEquals(usage.total, usage.cache + usage.downloadBytes + usage.reclaimable + usage.appDataBytes)
            val cache = File(data, "cache")
            assertEquals(1024L, cacheBytes(cache))
            clearCacheFiles(cache)
            assertTrue(cache.isDirectory && font.isFile)
            assertEquals(0L, cacheBytes(cache))
            dao.upsert(DownloadEntryEntity(3, "illust", status = "pending"))
            claims.withClaim("illust:4") { assertEquals(1024L, manager.clean(scan)) }
            assertTrue(!orphan.exists())
            assertTrue(listOf(partial, image, gallery, page, locked, privateBook, font, dbFile, unrelated).all(File::isFile))
            assertEquals(1024L, manager.scan().reclaimable)
        } finally {
            Files.deleteIfExists(link.toPath())
            Files.deleteIfExists(cacheLink.toPath())
            data.deleteRecursively()
            db.close()
        }
    }
}
