package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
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

    @Test fun deletingPendingMp4PreservesSharedDirectoryAndZip() {
        val dir = root.newFolder("Downloads", "ugoira_1")
        val zip = dir.resolve("ugoira.zip").apply { createNewFile() }
        val entry = DownloadEntryEntity(1, "ugoira", format = "MP4")
        deletePrivateArtifact(root.root, entry, dir)
        assertTrue(zip.isFile)
        val mp4 = dir.resolve("ugoira_1.mp4").apply { createNewFile() }
        deletePrivateArtifact(root.root, entry, mp4)
        assertFalse(mp4.exists())
        assertTrue(zip.isFile)
    }

    @Test fun onlyMatchingIllustrationDirectoryCanBeRemoved() {
        val dir = root.newFolder("Downloads", "pixiv_1")
        dir.resolve("p_0.jpg").createNewFile()
        deletePrivateArtifact(root.root, DownloadEntryEntity(2, "illust"), dir)
        assertTrue(dir.exists())
        deletePrivateArtifact(root.root, DownloadEntryEntity(1, "illust"), dir)
        assertFalse(dir.exists())
    }
}
