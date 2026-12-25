package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.dao.DownloadFileRef
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadStorageTest {
    @get:Rule val root = TemporaryFolder()
    private val claims = DownloadClaimRegistry()

    private fun sample(path: String, size: Int = 100) =
        File(root.root, "Downloads/$path").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(size))
        }

    @Test fun chapterCheckpointsAndUnacknowledgedExportsReturnOnlyToTheirOwner() = runTest {
        val directory = novelCheckpointDirectory(root.root, 29, "TXT", "")
        val account = kotlinx.coroutines.flow.MutableStateFlow(11L)
        val legacyChapter = sample("novels/.export_29_TXT_single/chapter_0_29.json")
        val receipt = File(directory, ".committed_path")
        for (uid in listOf(11L, 12L, 11L, 12L)) {
            account.value = uid
            whileAccountActive(account, uid) {
                bindDownloadCheckpoint(directory, directory = true)
                if (!receipt.exists()) {
                    assertEquals(uid == 11L, legacyChapter.exists())
                    legacyChapter.writeText("chapter-$uid")
                    writePublicationReceipt(receipt, "book-$uid")
                }
                assertEquals("chapter-$uid", legacyChapter.readText())
                assertEquals("book-$uid", receipt.readText())
            }
        }
        val ref = DownloadFileRef("novel", 29, "TXT", "", null)
        assertEquals(0L, scanDownloads(root.root, listOf(ref)).reclaimable)
        val usage = scanDownloads(root.root, emptyList())
        assertEquals(2, usage.unused.size)
        assertEquals(0L, cleanUnused(root.root, usage, claims) { _, _ -> listOf(ref) })
        assertEquals(usage.checkpoints, cleanUnused(root.root, usage, claims) { _, _ -> emptyList() })
    }

    @Test fun categoriesDoNotOverlapAndUnknownFilesAreNeverSwept() = runTest {
        val image = sample("pixiv_1/p_1.jpg")
        val part = sample("pixiv_2/p_1.jpg.part")
        val novel = sample("novels/book.pdf")
        val unindexedBook = sample("novels/old.epub")
        val gallery = sample("illusts/author/art.jpg")
        val unknown = sample("pixiv_3/important.txt")
        val frame = sample("ugoira_4/frames/000001.jpg")
        val temp = sample("novels/.export_5_EPUB_series/chapter_0_5.json")
        val retry = sample("novels/.export_5_EPUB_single/chapter_0_5.json")
        val refs = listOf(
            DownloadFileRef("illust", 1, "", "", null),
            DownloadFileRef("novel", 5, "EPUB", "", null),
            DownloadFileRef("novel", 9, "PDF", "", novel.path),
        )
        val usage = scanDownloads(root.root, refs)
        assertEquals(200L, usage.downloads)
        assertEquals(200L, usage.orphaned)
        assertEquals(200L, usage.checkpoints)
        assertEquals(300L, usage.other)
        assertEquals(300L, usage.reclaimable)
        assertEquals(300L, cleanUnused(root.root, usage, claims) { _, _ -> refs })
        assertTrue(listOf(part, frame, temp).none(File::exists))
        assertTrue(listOf(image, novel, unindexedBook, gallery, unknown, retry).all(File::exists))
        assertEquals(0L, scanDownloads(root.root, refs).reclaimable)
    }

    @Test fun cancelledCleanupStopsAtTheLastOwnershipCheckAndNextScanCanFinish() = runTest {
        val files = (1..3).map { sample("pixiv_$it/p_1.jpg.part") }
        val registered = sample("pixiv_4/p_1.jpg")
        val protected = listOf(DownloadFileRef("illust", 4, "", "", null))
        val snapshot = scanDownloads(root.root, protected)
        var checked = 0
        val worker = launch {
            cleanUnused(root.root, snapshot, claims) { _, _ ->
                if (++checked == 2) currentCoroutineContext().cancel()
                protected
            }
        }
        worker.join()
        assertTrue(worker.isCancelled)
        assertEquals(2, files.count(File::exists))
        val next = scanDownloads(root.root, protected)
        assertEquals(200L, next.reclaimable)
        assertEquals(200L, cleanUnused(root.root, next, claims) { _, _ -> protected })
        assertTrue(registered.isFile)
        assertEquals(0L, scanDownloads(root.root, protected).reclaimable)
    }

    @Test fun confirmationDoesNotAuthorizeNewOrChangedFiles() = runTest {
        val replaced = sample("pixiv_1/p_1.jpg")
        val existing = sample("pixiv_2/p_1.jpg")
        val snapshot = scanDownloads(root.root, emptyList())
        replaced.writeBytes(ByteArray(150))
        val added = sample("pixiv_2/p_2.jpg")
        val late = sample("pixiv_3/p_1.jpg")
        assertEquals(0L, cleanUnused(root.root, snapshot, claims) { _, _ -> emptyList() })
        assertTrue(listOf(replaced, existing, added, late).all(File::exists))
    }

    @Test fun cleanupChecksNewOwnersAndSharesTheWorkersLocks() = runTest {
        val gif = sample("ugoira_33/ugoira_33.gif")
        val page = sample("pixiv_9/p_1.jpg")
        val checkpoint = sample("novels/.export_2_TXT_series/chapter_0_2.json")
        val snapshot = scanDownloads(root.root, emptyList())
        claims.withClaims(listOf(ArtifactKey.ugoiraFramesLock(33), ArtifactKey.novel(2, "TXT", "series"))) {
            val removed = cleanUnused(root.root, snapshot, claims) { type, id ->
                listOf(DownloadFileRef(type, id, "", "", null))
            }
            assertEquals(0L, removed)
        }
        assertTrue(listOf(gif, page, checkpoint).all(File::exists))
        val protected = listOf(DownloadFileRef("ugoira", 33, "ZIP", "", null))
        assertEquals(200L, cleanUnused(root.root, snapshot, claims) { _, _ -> protected })
        assertTrue(gif.isFile)
    }

    @Test fun cancelledBatchCleansIncompleteFilesAndRestoresTheLastPublishedNovel() {
        val image = sample("pixiv_7/p_1.jpg")
        val pending = sample("pixiv_7/p_2.jpg.part")
        val other = sample("pixiv_8/p_1.jpg")
        val row = DownloadEntryEntity(7, "illust", localPath = image.parent, activeBatchId = 9)
        assertNull(cancelBatchEntry(root.root, row))
        assertFalse(image.exists())
        assertFalse(pending.exists())
        assertTrue(other.exists())
        val old = sample("novels/old.pdf")
        val checkpoint = sample("novels/.export_5_PDF_single/chapter_0_5.json")
        val prior = DownloadEntryEntity(5, "novel", format = "PDF", activeBatchId = 9, localPath = old.path)
        val restored = cancelBatchEntry(root.root, prior)
        assertEquals(prior.copy(status = "done", progress = 100, activeBatchId = null), restored)
        assertFalse(checkpoint.exists())
        assertTrue(old.exists())
    }

    @Test fun interruptedPublishKeepsTheReceiptForRetryAndCleanupWaitsForPageWriters() = runTest {
        val page = sample("pixiv_71/p_1.jpg")
        val receipt = sample("pixiv_71/.p_1.jpg.gallery")
        val book = sample("novels/.export_71_TXT_single/.committed_path")
        for (entry in listOf(
            DownloadEntryEntity(71, "illust", activeBatchId = 1, localPath = page.parent),
            DownloadEntryEntity(71, "novel", format = "TXT", activeBatchId = 1),
        )) {
            val detached = cancelBatchEntry(root.root, entry)
            assertEquals(entry.copy(status = "failed", activeBatchId = null), detached)
        }
        val snapshot = scanDownloads(root.root, listOf(DownloadFileRef("novel", 71, "TXT", "", null)))
        claims.withClaim(ArtifactKey.illustFiles(71)) {
            assertEquals(0L, cleanUnused(root.root, snapshot, claims) { _, _ -> emptyList() })
        }
        assertTrue(listOf(page, receipt, book).all(File::isFile))
    }

    @Test fun animationMigrationLeavesTheOriginalUntouchedAndDoesNotReimportBadBytes() {
        val original = sample("ugoira_41/ugoira.zip", 300)
        val source = sample("ugoira_41/ugoira_mp4_source.zip", 30)
        val pending = File(original.path + ".part")
        val encoder = File(source.path + ".part")
        adoptAnimationPrefix(original, pending, original = true)
        assertTrue(original.isFile && original.readBytes().contentEquals(pending.readBytes()))
        adoptAnimationPrefix(source, encoder, original = false)
        assertEquals(30L, encoder.length())
        assertFalse(source.exists())
        pending.delete()
        sample("ugoira_41/.ugoira.zip.part.owner")
        adoptAnimationPrefix(original, pending, original = true)
        assertFalse(pending.exists())
        assertEquals(300L, original.length())
        assertEquals(30L, encoder.length())
    }

    @Test fun batchCleanupKeepsFinishedAndMismatchedDirectories() {
        val file = sample("pixiv_8/p_1.jpg")
        val done = DownloadEntryEntity(8, "illust", localPath = file.parent, activeBatchId = 9, status = "done")
        assertEquals("done", cancelBatchEntry(root.root, done)?.status)
        val mismatch = done.copy(targetId = 7, status = "downloading")
        assertEquals("failed", cancelBatchEntry(root.root, mismatch)?.status)
        assertTrue(file.exists())
    }
}
