package com.pixiv.reader.core.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineNovelReadingTest {
    @Test
    fun localSourcesCoexistWithOnlineAndFollowPublishedDownloads() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        try {
            val reading = db.readingProgressDao()
            val downloads = db.downloadEntryDao()
            suspend fun recent() = reading.observeRecentUnfinished(20).first().map { it.entry.sourceKey }
            val online = ReadingProgressEntity(7, seriesId = 2, charOffset = 31, percentage = 25, updatedAt = 10)
            val local = online.copy(seriesId = 0)
            val book = DownloadEntryEntity(7, "novel", format = "EPUB", localPath = "book.epub", status = "done")
            reading.upsert(online)
            reading.upsert(local.copy(sourceKey = "EPUB:", updatedAt = 11))
            reading.upsert(local.copy(sourceKey = "TXT:series", updatedAt = 12))
            reading.upsert(local.copy(sourceKey = "EPUB:partial_a", updatedAt = 13))
            reading.upsert(local.copy(sourceKey = "EPUB:partial_b", updatedAt = 14))
            downloads.upsert(book)
            downloads.upsert(book.copy(format = "TXT", scopeKey = "series", status = "failed"))
            downloads.upsert(book.copy(scopeKey = "partial_a"))
            downloads.upsert(book.copy(scopeKey = "partial_b", localPath = null))
            assertEquals(listOf("EPUB:partial_a", "TXT:series", "EPUB:", ""), recent())

            downloads.delete(book)
            assertEquals(listOf("EPUB:partial_a", "TXT:series", ""), recent())
            reading.upsert(online.copy(novelId = 8, percentage = 100, updatedAt = 20))
            assertEquals(listOf("EPUB:partial_a", "TXT:series"), recent())
            reading.upsert(local.copy(sourceKey = "EPUB:partial_a", percentage = 100, updatedAt = 21))
            assertEquals(listOf("TXT:series"), recent())

            downloads.upsert(book.copy(scopeKey = "partial"))
            reading.upsert(local.copy(sourceKey = "EPUB:partial:old", updatedAt = 22))
            reading.upsert(local.copy(sourceKey = "EPUB:partial:new", updatedAt = 23))
            assertEquals(listOf("EPUB:partial:new", "TXT:series"), recent())
            reading.upsert(local.copy(sourceKey = "EPUB:partial:new", percentage = 100, updatedAt = 24))
            assertEquals(listOf("TXT:series"), recent())
        } finally {
            db.close()
        }
    }
}
