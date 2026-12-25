package com.pixiv.reader.feature.novel.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.data.readableProgress
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentReadingDeviceTest {
    @Test fun localAndOnlineRemainReachableBehindOneHundredMissingPaths() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val book = File.createTempFile("reading", ".txt", context.cacheDir)
        try {
            book.writeText("chapter".repeat(101))
            val progress = db.readingProgressDao()
            val downloads = db.downloadEntryDao()
            val local = ReadingProgressEntity(1, sourceKey = "TXT:", updatedAt = 2, charOffset = 700)
            progress.upsert(local.copy(sourceKey = "", updatedAt = 1, charOffset = 5))
            progress.upsert(local)
            val published = DownloadEntryEntity(1, "novel", format = "TXT", status = "done", localPath = book.path)
            downloads.upsert(published)
            for (id in 2L..101L) {
                downloads.upsert(published.copy(targetId = id, localPath = "${book.path}-missing-$id"))
                progress.upsert(local.copy(novelId = id, updatedAt = id + 2))
            }
            suspend fun recent() = progress.readableProgress(context).first()
            assertEquals(listOf(1L, 1L), recent().map { it.novelId })
            assertEquals(listOf(700, 5), recent().map { it.charOffset })
            progress.clearOnlineProgress()
            assertEquals(listOf("TXT:"), recent().map { it.sourceKey })
            book.delete()
            assertEquals(0, recent().size)
            assertEquals(700, progress.getByNovel(1, "TXT:")?.charOffset)
            book.writeText("chapter".repeat(101))
            assertEquals(700, recent().single().charOffset)
        } finally {
            book.delete()
            db.close()
        }
    }
}
