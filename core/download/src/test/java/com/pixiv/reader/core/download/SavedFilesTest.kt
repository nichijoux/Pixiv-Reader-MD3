package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.dao.DownloadFileRef
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private val root get() = folder.root
    private val dir get() = File(root, "Downloads/pixiv_7")
    private val work get() = DownloadEntryEntity(7, "illust", localPath = dir.path, pageCount = 2)
    private val book get() = DownloadEntryEntity(8, "novel", format = "TXT", localPath = File(root, "Downloads/novels/a.txt").path)

    private fun sign(key: String, path: String, source: File) {
        runBlocking {
            whileAccountActive(MutableStateFlow(10L), 10L) { rememberSavedFile(root, key, path, source) }
        }
    }

    private fun page(n: Int, uri: String? = null): File {
        dir.mkdirs()
        val source = File(dir, "p_$n.jpg").apply { writeText("image$n") }
        val copy = File(root, "Downloads/illusts/$n.jpg")
        if (uri == null) source.copyTo(copy)
        val path = uri ?: copy.path
        File(dir, ".${source.name}.gallery").writeText("$n.jpg\n$path")
        sign(source.path, path, source)
        return copy
    }

    private fun remove(entry: DownloadEntryEntity, vararg refs: DownloadFileRef) {
        deleteSavedFiles(root, entry, refs.toList(), 10, {}) { _, _ -> error("unexpected URI") }
    }

    @Test fun oldSinglePageAndSharedPagesStayInScope() {
        val first = page(1)
        val second = page(2)
        val unrelated = File(dir, "notes").apply { writeText("keep") }
        val old = work.copy(payloadJson = """{"downloadPageIndex":0}""")
        remove(old, DownloadFileRef("illust", 7, "", "page:0", dir.path))
        assertTrue(first.exists())
        remove(old)
        assertFalse(first.exists())
        assertTrue(second.exists())
        remove(work, DownloadFileRef("illust", 7, "", "page:1", null))
        assertTrue(second.exists())
        remove(work)
        assertFalse(second.exists())
        assertEquals("keep", unrelated.readText())
    }

    @Test fun permissionFailureOnSecondPageRetainsRetryEvidence() {
        page(1, "content://media/external/images/media/1")
        page(2, "content://media/external/images/media/2")
        val calls = mutableListOf<String>()
        assertThrows(SecurityException::class.java) {
            deleteSavedFiles(root, work, emptyList(), 10, {}) { path, _ ->
                calls += path
                if (calls.size == 2) throw SecurityException()
            }
        }
        assertEquals(1, dir.listFiles()!!.count { it.name.endsWith(".gallery") })
        deleteSavedFiles(root, work, emptyList(), 10, {}) { path, _ -> calls += path }
        assertEquals(3, calls.size)
        assertEquals(calls[1], calls[2])
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun booksRequireOwnerUniqueReferenceAndUnchangedBytes() {
        val file = File(book.localPath!!).apply { parentFile!!.mkdirs(); writeText("book") }
        remove(book)
        assertTrue(file.exists())
        sign(ArtifactKey.novel(8, "TXT"), file.path, file)
        assertThrows(IllegalStateException::class.java) {
            deleteSavedFiles(root, book, emptyList(), 11, {}) { _, _ -> error("unexpected") }
        }
        remove(book, DownloadFileRef("novel", 9, "TXT", "", file.path))
        assertTrue(file.exists())
        file.writeText("edit")
        assertThrows(IllegalStateException::class.java) { remove(book) }
        assertEquals("edit", file.readText())
        file.writeText("book")
        remove(book)
        assertFalse(file.exists())
        remove(book)
    }

    @Test fun missingCopyAndUnrelatedReceiptAreSafe() {
        val first = page(1)
        assertTrue(first.delete())
        remove(work)
        assertFalse(File(dir, "p_1.jpg").exists())
        val second = page(2)
        val unrelated = File(root, "other").apply { writeText("image2") }
        File(dir, ".p_2.jpg.gallery").writeText("2.jpg\n${unrelated.path}")
        assertThrows(IllegalStateException::class.java) { remove(work) }
        assertTrue(unrelated.exists())
        assertTrue(second.exists())
    }

    @Test fun aliasesAndActiveBatchProtectDocuments() {
        val path = "content://provider/tree/root/document/root%3Abooks%2Fa"
        val alias = "content://provider/tree/root%3Abooks/document/root%3Abooks%2Fa"
        val entry = book.copy(localPath = path)
        sign(ArtifactKey.novel(8, "TXT"), path, folder.newFile().apply { writeText("book") })
        val ref = DownloadFileRef("novel", 8, "TXT", "", path)
        remove(entry, ref, ref.copy(localPath = null))
        remove(entry, ref, ref.copy(targetId = 9, localPath = alias))
        var deleted = false
        deleteSavedFiles(root, entry, listOf(ref), 10, {}) { uri, _ ->
            assertEquals(path, uri)
            deleted = true
        }
        assertTrue(deleted)
    }

    @Test fun checkpointRequiresOwnerAndLeavesUnknownFiles() {
        val cache = novelCheckpointDirectory(root, 8, "TXT", "").apply { mkdirs() }
        val owner = File(cache, ".owner").apply { writeText("11") }
        val chapter = File(cache, "chapter_1_8.json").apply { writeText("cache") }
        val other = File(cache, "unrelated").apply { writeText("keep") }
        assertThrows(IllegalStateException::class.java) { remove(book) }
        assertTrue(chapter.exists())
        owner.writeText("10")
        remove(book)
        assertFalse(chapter.exists())
        assertEquals("keep", other.readText())
    }

    @Test fun conflictingPageOwnerAndStaleSessionStopRemoval() {
        val copy = page(1)
        val owner = File(dir, ".p_1.jpg.part.owner").apply { writeText("11") }
        assertThrows(IllegalStateException::class.java) { remove(work) }
        owner.writeText("10")
        assertThrows(IllegalStateException::class.java) {
            deleteSavedFiles(root, work, emptyList(), 10, { error("stale") }) { _, _ -> error("unexpected") }
        }
        assertTrue(copy.exists())
    }

    @Test fun committedBookBeforeIndexUpdateUsesOnlySignedReference() {
        val cache = novelCheckpointDirectory(root, 8, "TXT", "").apply { mkdirs() }
        File(cache, ".owner").writeText("10")
        val file = File(book.localPath!!).apply { writeText("published") }
        File(cache, ".committed_path").writeText(file.path)
        sign(ArtifactKey.novel(8, "TXT"), file.path, file)
        remove(book.copy(localPath = null))
        assertFalse(file.exists())
        assertFalse(cache.exists())
    }

    @Test fun legacyBookWithoutKnownCheckpointKeepsExportedFile() {
        val file = File(root, "Downloads/novels/legacy.pixiv").apply {
            parentFile!!.mkdirs()
            writeText("legacy")
        }
        remove(book.copy(format = "PIXIV", localPath = file.path))
        assertTrue(file.exists())
    }

    @Test fun animationArchiveDoesNotRemoveOtherFormats() {
        val directory = File(root, "Downloads/ugoira_7").apply { mkdirs() }
        val archive = File(directory, "ugoira.zip").apply { writeText("archive") }
        val gif = File(directory, "ugoira_7.gif").apply { writeText("gif") }
        sign(archive.path, archive.path, archive)
        remove(DownloadEntryEntity(7, "ugoira", format = "ZIP", localPath = archive.path))
        assertFalse(archive.exists())
        assertTrue(gif.exists())
    }
}
