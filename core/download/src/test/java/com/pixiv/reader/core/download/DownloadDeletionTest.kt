package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadDeletionTest {
    @get:Rule val root = TemporaryFolder()

    @Test fun forgettingHistoryNeverDeletesExportsOrAnotherFormatsFile() {
        val book = DownloadEntryEntity(73, "novel", format = "TXT")
        val path = root.newFile("exported.txt").path
        for (external in listOf("content://media/external/downloads/8", "content://provider/tree/book", path)) {
            assertEquals(null, book.copy(localPath = external).deletionPath(root.root))
            assertEquals(null, DownloadEntryEntity(73, "illust", localPath = external).deletionPath(root.root))
        }
        val dir = root.newFolder("Downloads", "ugoira_73")
        val zip = dir.resolve("ugoira.zip").path
        val mp4 = DownloadEntryEntity(73, "ugoira", localPath = zip, format = "MP4")
        assertEquals(null, mp4.deletionPath(root.root))
        assertEquals(zip, mp4.copy(format = "ZIP").deletionPath(root.root))
    }

    @Test fun cancellationPreservesPublishedWorkAndCannotAffectANewAttempt() {
        val running = DownloadEntryEntity(1, "illust", status = "downloading", progress = 53,
            format = "", scopeKey = "page:1", localPath = "private/page", pageCount = 3, updatedAt = 42)
        assertTrue(running.sameRecord(running.copy(progress = 77)))
        assertFalse(running.sameRecord(running.copy(updatedAt = 43)))
        assertFalse(running.sameRecord(running.copy(scopeKey = "")))
        val cancelled = requireNotNull(running.cancelledRecord())
        assertEquals(running.copy(status = "cancelled", updatedAt = cancelled.updatedAt), cancelled)
        assertTrue(cancelled.downloadRow().canRetry)
        assertFalse(cancelled.copy(pageCount = 1).downloadRow().canRetry)
        assertFalse(cancelled.downloadRow().canCancel)
        assertEquals(null, running.copy(activeBatchId = 3).cancelledRecord())
        assertEquals(null, running.copy(status = "done").cancelledRecord())
        val book = running.copy(targetType = "novel", format = "EPUB", scopeKey = "")
        assertEquals(book.copy(status = "done", progress = 100), book.cancelledRecord())
        assertFalse(book.copy(status = "failed", scopeKey = "partial", seriesId = 2).downloadRow().canRetry)
    }

    @Test fun notificationCannotCancelFinishedOrBatchOwnedEntries() {
        val entry = DownloadEntryEntity(1, "novel")
        assertTrue(entry.canCancelFromNotification())
        assertTrue(entry.copy(status = "downloading").canCancelFromNotification())
        assertFalse(entry.copy(activeBatchId = 42).canCancelFromNotification())
        assertFalse(entry.copy(status = "done").canCancelFromNotification())
        assertFalse(entry.copy(status = "failed").canCancelFromNotification())
    }

    @Test fun failedOrDeniedFileDeletionKeepsRecord() = runTest {
        val path = "content://provider/document/item"
        val result = removeDownloadRecord(path, { false }) { error("record lost") }
        assertEquals(DownloadDeleteResult.FAILED, result)
        val denied = runCatching {
            removeDownloadRecord(path, { throw SecurityException() }) { error("record lost") }
        }
        assertTrue(denied.exceptionOrNull() is SecurityException)
    }

    @Test fun deletesFileBeforeRecordAndAllowsAlreadyMissingFiles() = runTest {
        val file = root.newFile("novel.txt")
        val entry = DownloadEntryEntity(1, "novel", localPath = file.path)
        repeat(2) {
            val result = removeDownloadRecord(entry.localPath, { deletePrivateArtifact(root.root, entry, file) }) {
                assertFalse(file.exists())
                true
            }
            assertEquals(DownloadDeleteResult.DELETED, result)
        }
        val result = removeDownloadRecord(null, { error("no path") }) { false }
        assertEquals(DownloadDeleteResult.BUSY, result)
    }

    @Test fun deletingPendingMp4PreservesSharedDirectoryAndZip() {
        val dir = root.newFolder("Downloads", "ugoira_1")
        val zip = dir.resolve("ugoira.zip").apply { createNewFile() }
        val entry = DownloadEntryEntity(1, "ugoira", format = "MP4")
        assertTrue(deletePrivateArtifact(root.root, entry, dir))
        assertTrue(zip.isFile)
        val mp4 = dir.resolve("ugoira_1.mp4").apply { createNewFile() }
        deletePrivateArtifact(root.root, entry, mp4)
        assertFalse(mp4.exists())
        assertTrue(zip.isFile)
    }

    @Test fun deletingLegacyIllustrationWithMissingPathAlsoRemovesPartialPages() = runTest {
        val entry = DownloadEntryEntity(9, "illust", status = "failed")
        val dir = root.newFolder("Downloads", "pixiv_9")
        dir.resolve("p_1.jpg.part").createNewFile()
        val result = removeDownloadRecord(
            entry.deletionPath(root.root),
            { deletePrivateArtifact(root.root, entry, java.io.File(it)) },
        ) {
            assertFalse(dir.exists())
            true
        }
        assertEquals(DownloadDeleteResult.DELETED, result)
    }

    @Test fun deletingFailedExportWithoutPathOnlyRemovesTheSelectedCheckpoint() = runTest {
        val scope = "partial_" + "a".repeat(64)
        fun create(format: String, key: String) = novelCheckpointDirectory(root.root, 7, format, key).apply {
            mkdirs()
            resolve("chapter_0_7.json").createNewFile()
        }
        val siblings = listOf(create("TXT", scope), create("EPUB", ""), create("EPUB", "series"), create("EPUB", "partial"))
        val target = create("EPUB", scope)
        val result = removeDownloadRecord(null, { error("missing path") }, {
            clearNovelCheckpoint(root.root, 7, "EPUB", scope)
        }) { !target.exists() }
        assertEquals(DownloadDeleteResult.DELETED, result)
        assertTrue(siblings.all { it.isDirectory })
        assertTrue(runCatching { novelCheckpointDirectory(root.root, 7, "TXT", "../series") }.isFailure)
    }

    @Test fun deletionStopsOnFileOrCheckpointFailure() = runTest {
        val denied = removeDownloadRecord("content://old", { false }, { error("checkpoint lost") }) {
            error("record lost")
        }
        assertEquals(DownloadDeleteResult.FAILED, denied)
        assertEquals(DownloadDeleteResult.FAILED, removeDownloadRecord(null, { true }, { false }) { error("record lost") })
    }

    @Test fun onlyMatchingIllustrationDirectoryCanBeRemoved() {
        val dir = root.newFolder("Downloads", "pixiv_1")
        dir.resolve("p_0.jpg").createNewFile()
        assertFalse(deletePrivateArtifact(root.root, DownloadEntryEntity(2, "illust"), dir))
        assertTrue(dir.exists())
        deletePrivateArtifact(root.root, DownloadEntryEntity(1, "illust"), dir)
        assertFalse(dir.exists())
    }
}
