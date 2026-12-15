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

    @Test fun onlyMatchingIllustrationDirectoryCanBeRemoved() {
        val dir = root.newFolder("Downloads", "pixiv_1")
        dir.resolve("p_0.jpg").createNewFile()
        assertFalse(deletePrivateArtifact(root.root, DownloadEntryEntity(2, "illust"), dir))
        assertTrue(dir.exists())
        deletePrivateArtifact(root.root, DownloadEntryEntity(1, "illust"), dir)
        assertFalse(dir.exists())
    }
}
