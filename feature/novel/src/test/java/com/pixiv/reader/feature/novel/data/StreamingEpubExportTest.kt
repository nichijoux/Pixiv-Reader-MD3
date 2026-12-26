package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.novel.export.EpubImageSource
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.stageExport
import com.pixiv.reader.core.novel.export.writeStreamedEpub
import com.pixiv.reader.core.novel.export.writeDocx
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.pixiv.reader.core.novel.export.EpubImageRef
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StreamingEpubExportTest {
    @get:Rule val root = TemporaryFolder()

    private val chapters = listOf(
        Novel(id = 1L, title = "Chapter") to NovelDocument(
            blocks = listOf(NovelBlock.Image("missing"), NovelBlock.Image("art")),
            fullText = "",
            textLength = 0,
        ),
    )
    private val cover = EpubImageSource("cover", EpubImageRef("cover.png", "image/png"))
    private val missing = EpubImageSource("missing", EpubImageRef("img_0_0.jpg", "image/jpeg"))
    private val art = EpubImageSource("art", EpubImageRef("img_0_1.webp", "image/webp"))

    private suspend fun <T> withStagedEpub(
        directory: File, book: ExportBook, images: List<EpubImageSource>, css: String,
        downloadImage: suspend (String, OutputStream) -> Boolean, publish: suspend (File) -> T,
    ): T {
        val job = currentCoroutineContext()
        return stageExport(directory.resolve(".epub.part"), write = { output ->
            book.writeStreamedEpub(output, css, directory.resolve(".epub-image.part"), images,
                { job.ensureActive() }, downloadImage)
        }, publish = publish)
    }

    @Test fun publishesCompleteArchiveWithOnlyFullyDownloadedImages() = runTest {
        val directory = root.newFolder("export")
        val chunk = ByteArray(16 * 1024) { 7 }
        val size = chunk.size * 128L
        val result = withStagedEpub(
            directory,
            chapters.exportBook("Novel"),
            listOf(cover, missing, art),
            "p { color: black; }",
            downloadImage = { url, out ->
                when (url) {
                    "cover" -> { out.write(1); true }
                    "missing" -> { out.write(2); false }
                    else -> {
                        repeat(128) { out.write(chunk) }
                        true
                    }
                }
            },
        ) { file ->
            ZipFile(file).use { zip ->
                val first = zip.entries().nextElement()
                assertEquals("mimetype", first.name)
                assertEquals(ZipEntry.STORED, first.method)
                assertEquals("application/epub+zip", zip.readText(first.name))
                assertEquals(size, zip.getEntry("OEBPS/Images/img_0_1.webp").size)
                assertNull(zip.getEntry("OEBPS/Images/img_0_0.jpg"))
                assertTrue(zip.readText("OEBPS/content.opf").contains("properties=\"cover-image\""))
                assertTrue(zip.readText("OEBPS/content.opf").contains("image/webp"))
                val chapter = zip.readText("OEBPS/Text/Section1.xhtml")
                assertTrue(chapter.contains("../Images/img_0_1.webp"))
                assertFalse(chapter.contains("../Images/img_0_0.jpg"))
            }
            "published"
        }
        assertEquals("published", result)
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun downloadCancellationPreventsPublicationAndCleansStaging() = runTest {
        val directory = root.newFolder("export")
        val canceled = CancellationException("stopped")
        val result = runCatching {
            withStagedEpub(
                directory, chapters.exportBook(null), listOf(art), "",
                downloadImage = { _, out -> out.write(1); throw canceled },
                publish = { error("do not publish incomplete export") },
            )
        }
        assertSame(canceled, result.exceptionOrNull())
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun failedPublishCleansStagingAndDoesNotTouchExistingExport() = runTest {
        val old = root.newFile("previous.epub").apply { writeText("keep") }
        val directory = root.newFolder("export")
        val failure = IOException("target unavailable")
        val result = runCatching {
            withStagedEpub(
                directory, chapters.exportBook(null), emptyList(), "",
                downloadImage = { _, _ -> error("no images requested") },
                publish = { throw failure },
            )
        }
        assertSame(failure, result.exceptionOrNull())
        assertEquals("keep", old.readText())
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun docxStreamPublishesOnlyCompleteArchivesAndCleansFailedCopies() = runTest {
        val directory = root.newFolder("docx")
        val failure = IOException("publish")
        val result = runCatching {
            stageExport(directory.resolve(".docx.part"), write = { output ->
                chapters.exportBook(null).writeDocx(output)
            }) { staged ->
                ZipFile(staged).use { zip ->
                    assertTrue(zip.readText("word/document.xml").endsWith("</w:document>"))
                    assertTrue(zip.readText("word/styles.xml").contains("Heading1"))
                }
                throw failure
            }
        }
        assertSame(failure, result.exceptionOrNull())
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    private fun ZipFile.readText(name: String): String =
        getInputStream(getEntry(name)).bufferedReader(Charsets.UTF_8).use { it.readText() }
}
