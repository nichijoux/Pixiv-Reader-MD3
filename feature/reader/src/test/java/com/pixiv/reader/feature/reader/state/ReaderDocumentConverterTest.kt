package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import com.pixiv.reader.testing.DocumentSamples
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class ReaderDocumentConverterTest {
    @Test fun shorterTextStillStartsAtOriginalOffset() {
        val source = TxtNovelParser.parse(DocumentSamples.chapters)
        val display = androidReaderDocumentConverter().convert(source, 1)
        assertEquals(DocumentSamples.chapters, display.fullText)
        assertEquals(NovelBlock.Paragraph(DocumentSamples.converted, 700, 704), display.blocks[140])
        assertEquals(5, display.blocks[1].startChar)
    }

    @Test
    fun convertsBlocksIndependentlyWithoutCrossingNewlinesOrLosingImages() {
        val converter = androidReaderDocumentConverter()
        val image = NovelBlock.Image("cover")
        val blocks = listOf(
            NovelBlock.Heading("头", 1, 0, 1), image, NovelBlock.Quote("发", 2, 3),
            NovelBlock.Paragraph("头\n发", 4, 7), NovelBlock.Paragraph("头发", 8, 10),
        )
        val doc = NovelDocument(blocks, "头\n发\n头\n发\n头发")
        val result = converter.convert(doc, 1)
        assertSame(image, result.blocks[1])
        assertEquals(NovelBlock.Heading("頭", 1, 0, 1), result.blocks[0])
        assertEquals(NovelBlock.Quote("發", 2, 3), result.blocks[2])
        assertEquals(NovelBlock.Paragraph("頭\n發", 4, 7), result.blocks[3])
        assertEquals(NovelBlock.Paragraph("頭髮", 8, 10), result.blocks[4])
        assertSame(result, converter.convert(doc, 1))
    }

    @Test
    fun cancelledConversionDoesNotPoisonCache() {
        val doc = NovelDocument(listOf(NovelBlock.Paragraph("汉"), NovelBlock.Quote("语")), "汉\n语")
        val converter = androidReaderDocumentConverter()
        var checks = 0
        assertThrows(CancellationException::class.java) {
            converter.convert(doc, 1) { if (++checks == 2) throw CancellationException() }
        }
        assertEquals(listOf("漢", "語"), converter.convert(doc, 1).blocks.map { it.displayText() })
    }

    @Test
    fun lengthChangingConversionsKeepLineBoundariesInsideOriginalParagraph() {
        val block = NovelBlock.Paragraph("abcd", 10, 12)
        assertEquals(listOf(10, 10, 11, 11, 12), (0..4).map { block.originalOffset(it, 4) })
        assertEquals(listOf(10, 11, 12), (0..2).map { block.originalOffset(it, 2) })
    }

    @Test
    fun displayConversionPreservesOriginalOffsetsAndImages() {
        val image = NovelBlock.Image("cover")
        val source = NovelDocument(listOf(NovelBlock.Paragraph("𬘓", 0, 2), image), "𬘓")
        val converter = androidReaderDocumentConverter()
        val result = converter.convert(source, 1)
        assertEquals("𬘓", result.fullText)
        assertEquals(2, result.textLength)
        assertEquals(NovelBlock.Paragraph("紃", 0, 2), result.blocks.first())
        assertSame(image, result.blocks.last())
        assertSame(source, converter.convert(source, 0))
    }

    @Test
    fun cacheIsScopedToTheCurrentDocumentAndMode() {
        val converter = androidReaderDocumentConverter()
        fun document(text: String) = NovelDocument(listOf(NovelBlock.Quote(text)), text)
        val first = document("汉語")
        val simplified = converter.convert(first, 2)
        assertEquals(NovelBlock.Quote("汉语"), simplified.blocks.single())
        assertEquals(NovelBlock.Quote("漢語"), converter.convert(first, 1).blocks.single())
        assertSame(simplified, converter.convert(first, 2))
        assertEquals(NovelBlock.Quote("头发"), converter.convert(document("頭髮"), 2).blocks.single())
    }
}
