package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class ExportBookTest {
    @Test fun orderedSelectionRequiresAllChaptersAndDoesNotConfuseEmptyWithFull() {
        val first = listOf(9L, 7L, 11L)
        val chosen = listOf(7L, 9L, 7L)
        assertEquals(listOf(9L, 7L), planExportChapters(first + 9L, chosen) { it })
        assertEquals(listOf(7L, 9L), planExportChapters(first.reversed(), chosen) { it })
        assertEquals(first, planExportChapters(first, null) { it })
        assertNull(planExportChapters(first, emptyList()) { it })
        assertNull(planExportChapters(first.dropLast(1), listOf(11L, 7L)) { it })
        assertNull(planExportChapters(first + 9L, null) { it })
        assertNull(planExportChapters(first + 0L, null) { it })
    }

    @Test fun incompleteChaptersAreNeverReused() {
        val text = MarkdownNovelParser.parse("# 标题\n> 引用\n末尾")
        assertTrue(text.isCompleteChapter())
        assertFalse(text.copy(textLength = text.textLength - 1).isCompleteChapter())
        assertFalse(text.copy(fullText = text.fullText.replace("末尾", "损坏")).isCompleteChapter())
        assertFalse(NovelDocument.EMPTY.isCompleteChapter())
        assertTrue(NovelDocument(listOf(NovelBlock.Image("image")), "").isCompleteChapter())
    }

    private val chapters = listOf(
        ExportChapter("序章", NovelDocument(listOf(NovelBlock.Paragraph("　　云\r\n雪\r月"), NovelBlock.Image("a")), "")),
        ExportChapter("第一卷 山", NovelDocument(listOf(NovelBlock.Quote("海"), NovelBlock.Image("b")), "")),
        ExportChapter("终章", NovelDocument(listOf(NovelBlock.Heading("末尾"), NovelBlock.Separator()), "")),
    )
    private val book = ExportBook(4, "作者", "A < B", chapters, "风 & 雪")
    private val image = ExportImage("image2.jpg", byteArrayOf(1, 2), width = 100, height = 2000)

    @Test fun pdfBlocksPreserveLineBoundariesImagesAndChapterOrder() {
        val output = mutableListOf<String>()
        book.forEachPdfBlock(listOf(null, image), {}, text = {
            output += when (it) {
                is NovelBlock.Heading -> it.text
                is NovelBlock.Paragraph -> it.text
                is NovelBlock.Quote -> it.text
                is NovelBlock.Separator -> it.symbol
                is NovelBlock.Image -> error("图片错误进入了文本流")
            }
        }, picture = { output += it.ref })
        assertEquals(listOf("序章", "云\n雪\n月", "第一卷 山", "海", "image2.jpg", "终章", "末尾", "——————"), output)
        val pages = book.pdfContents(listOf(null, image), {}).toList()
        val picture = pages.filterIsInstance<PdfContent.Picture>().single()
        assertArrayEquals(image.bytes, picture.bytes)
        val quote = PdfContent.Text("> 海", PdfContent.Role.QUOTE)
        assertEquals(quote, pages[pages.indexOf(picture) - 1])
        val compact = book.pdfContents(listOf(null, image), {}, separateSections = false)
            .filterIsInstance<PdfContent.Text>().toList()
        assertTrue(PdfContent.Text("海", PdfContent.Role.QUOTE) in compact)
        assertFalse(compact.any { it.text == "\n" })
        assertEquals(0.35f, pdfImageScale(100, 2000, 400f, 700f), 0.00001f)
        assertEquals(0.2f, pdfImageScale(2000, 100, 400f, 700f), 0.00001f)
        assertEquals(1f, pdfImageScale(10, 10, 400f, 700f), 0f)
        assertEquals(0f, pdfImageScale(0, 10, 400f, 700f), 0f)
    }

    @Test fun docxWritesBeforeLastChapterAndClosesStreamOnCancellation() {
        var closed = false
        val sink = object : ByteArrayOutputStream() {
            override fun close() { closed = true }
        }
        var calls = 0
        assertThrows(CancellationException::class.java) {
            book.writeDocx(sink, listOf(null, image)) {
                if (++calls == 3) {
                    assertTrue(sink.size() > 0)
                    throw CancellationException()
                }
            }
        }
        assertTrue(closed)
        ZipInputStream(sink.toByteArray().inputStream()).use {
            assertFalse(generateSequence { it.nextEntry }.any { entry -> entry.name.startsWith("word/media/") })
        }
    }
}
