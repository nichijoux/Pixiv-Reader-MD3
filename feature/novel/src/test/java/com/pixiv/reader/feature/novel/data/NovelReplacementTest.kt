package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NovelReplacementTest {
    @get:Rule val root = TemporaryFolder()

    @Test fun newExportNeverOverwritesExistingFilesBeforeCommit() {
        val first = writePrivateExport(root.root, "book.txt", 7, byteArrayOf(1))
        val other = writePrivateExport(root.root, "book.txt", 7, byteArrayOf(2))
        val next = writePrivateExport(root.root, "book.txt", 7, byteArrayOf(3))
        assertArrayEquals(byteArrayOf(1), first.readBytes())
        assertArrayEquals(byteArrayOf(2), other.readBytes())
        assertArrayEquals(byteArrayOf(3), next.readBytes())
    }

    @Test fun failedReplacementCanStillOpenPublishedNovel() {
        val failed = DownloadEntryEntity(1, "novel", status = "failed")
        assertFalse(failed.hasPublishedNovel)
        assertTrue(failed.copy(localPath = "content://media/downloads/1").hasPublishedNovel)
    }
}
