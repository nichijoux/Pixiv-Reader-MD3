package com.pixiv.reader.feature.reader.data

import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.feature.reader.state.localProgressKey
import com.pixiv.reader.feature.reader.state.restoredPosition
import com.pixiv.reader.testing.DocumentSamples
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenDocumentDeviceTest {
    @Test fun selectedDownloadReadsAndWritesItsRoomKeyOnlyWhilePublicationMatches() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().context
        val db = Room.inMemoryDatabaseBuilder(context, PixivDatabase::class.java).build()
        val folder = File(context.cacheDir, "document-samples").apply { mkdirs() }
        val file = File.createTempFile("sample", ".txt", folder)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.document.samples", file).toString()
        try {
            file.writeText(DocumentSamples.chapters)
            val downloads = db.downloadEntryDao()
            val progress = db.readingProgressDao()
            val entry = DownloadEntryEntity(55, "novel", format = "TXT", localPath = uri, status = "done")
            downloads.upsert(entry)
            val online = ReadingProgressEntity(55, charOffset = 17)
            progress.upsert(online)
            val original = requireNotNull(loadLocalDocument(context, entry))
            val key = localProgressKey("TXT", "", original)
            progress.upsert(ReadingProgressEntity(55, sourceKey = key, charOffset = 700))
            val picked = requireNotNull(openDocument(context, uri))
            val book = requireNotNull(downloads.selectedBook(context, uri, picked.downloadFormat))
            val selected = localProgressKey(book.format, book.scopeKey, picked.document)
            val saved = requireNotNull(restoredPosition(progress.getByNovel(book.targetId, selected), 4, picked.document.textLength))
            assertEquals(700, saved.charOffset)
            progress.saveSelectedBook(saved.copy(charOffset = 5), book)
            assertEquals(5, progress.getByNovel(55, key)?.charOffset)
            assertEquals(online, progress.getByNovel(55))
            downloads.upsert(entry.copy(targetId = 56))
            assertNull(downloads.selectedBook(context, uri, picked.downloadFormat))
            downloads.upsert(entry.copy(localPath = "content://invalid/replaced"))
            progress.saveSelectedBook(saved.copy(charOffset = 99), book)
            assertEquals(5, progress.getByNovel(55, key)?.charOffset)
            progress.clearOnlineProgress()
            assertNull(progress.getByNovel(55))
            assertEquals(5, progress.getByNovel(55, key)?.charOffset)
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test fun contentUriUsesTheSameBytesForTextAndMarkdown() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().context
        val folder = File(context.cacheDir, "document-samples").apply { mkdirs() }
        for (extension in listOf("txt", "md")) {
            val file = File.createTempFile("book", ".$extension", folder)
            try {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.document.samples", file)
                suspend fun open(bytes: ByteArray): OpenDocument? {
                    file.writeBytes(bytes)
                    return openDocument(context, uri.toString())
                }
                with(DocumentSamples) {
                    for (input in listOf(utf8, bom, gb18030)) {
                        assertEquals(text, open(input)?.document?.fullText)
                    }
                    assertNull(open(truncated))
                    if (extension == "md") {
                        val image = open("![说明](data:image/png;base64,AA==)\n正文".encodeToByteArray())
                        assertEquals("说明\n正文", image?.document?.fullText)
                        assertNull(image?.downloadFormat)
                    }
                }
            } finally {
                file.delete()
            }
        }
    }
}
