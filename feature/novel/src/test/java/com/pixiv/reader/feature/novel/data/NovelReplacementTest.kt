package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.download.writePrivateExport
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.DownloadFailure
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NovelReplacementTest {
    @get:Rule val root = TemporaryFolder()

    @Test fun interruptedAndEmptyFilesAreNotPublished() {
        val old = writePrivateExport(root.root, "chapter", 91) { it.write(7) }
        val interrupted = runCatching {
            writePrivateExport(root.root, old.name, 91, { throw CancellationException() }) { it.write(5) }
        }
        assertTrue(interrupted.exceptionOrNull() is CancellationException)
        assertTrue(runCatching { writePrivateExport(root.root, old.name, 91) {} }.isFailure)
        assertTrue(runCatching { writePrivateExport(root.root, "../escape", 91) { it.write(5) } }.isFailure)
        assertEquals(listOf(old), root.root.listFiles()!!.toList())
        assertArrayEquals(byteArrayOf(7), old.readBytes())
        assertEquals("chapter_91", writePrivateExport(root.root, old.name, 91) { it.write(2) }.name)
    }

    @Test fun newExportNeverOverwritesExistingFilesBeforeCommit() {
        val first = writePrivateExport(root.root, "book.txt", 7) { it.write(1) }
        val other = writePrivateExport(root.root, "book.txt", 7) { it.write(2) }
        val next = writePrivateExport(root.root, "book.txt", 7) { it.write(3) }
        assertArrayEquals(byteArrayOf(1), first.readBytes())
        assertArrayEquals(byteArrayOf(2), other.readBytes())
        assertArrayEquals(byteArrayOf(3), next.readBytes())
    }

    @Test fun partialReplacementRequiresEverySelectedChapter() {
        val catalog = listOf(Novel(id = 7L), Novel(id = 8L))
        assertNull(selectExportChapters(catalog, listOf(7L, 9L)))
        assertNull(selectExportChapters(catalog, listOf(9L)))
        assertNull(selectExportChapters(catalog + catalog.first(), listOf(7L, 9L)))
    }

    @Test fun selectedChaptersFollowCatalogOrderAndSkipDuplicates() {
        val catalog = listOf(Novel(id = 7L), Novel(id = 8L), Novel(id = 9L))
        val selected = selectExportChapters(catalog + catalog.last(), listOf(9L, 7L, 9L))
        assertEquals(listOf(7L, 9L), selected?.map { it.id })
        assertEquals(catalog, selectExportChapters(catalog, null))
        assertEquals(catalog, selectExportChapters(catalog, emptyList()))
    }

    @Test fun batchAttemptCannotDetachOrFailTheEntryBeforeItsOwnerDecides() {
        val error = IllegalStateException("temporary")
        for (failure in DownloadFailure.entries) {
            assertNull(independentFailureStatus(error, 42L, failure))
        }
        assertEquals(DownloadEntryEntity.STATUS_PENDING, independentFailureStatus(error, null, DownloadFailure.RETRY))
        assertEquals(DownloadEntryEntity.STATUS_FAILED, independentFailureStatus(error, null, DownloadFailure.FINAL))
    }

    @Test(expected = CancellationException::class)
    fun cancellationEscapesWithoutWritingFailure() {
        independentFailureStatus(CancellationException("cancelled"), 42L, DownloadFailure.FINAL)
    }

    @Test fun failedReplacementCanStillOpenPublishedNovel() {
        val failed = DownloadEntryEntity(1, "novel", status = "failed")
        assertFalse(failed.hasPublishedNovel)
        assertTrue(failed.copy(localPath = "content://media/downloads/1").hasPublishedNovel)
    }
}
