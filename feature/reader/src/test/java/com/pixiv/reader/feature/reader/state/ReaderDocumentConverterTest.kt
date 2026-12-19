package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class ReaderDocumentConverterTest {
    @Test
    fun shortBlocksAreBatchedWithoutCrossingEmbeddedNewlinesOrLosingImages() {
        val calls = mutableListOf<String>()
        val converter = ReaderDocumentConverter { text, _ ->
            calls.add(text)
            text.uppercase()
        }
        val image = NovelBlock.Image("cover")
        val blocks = listOf(
            NovelBlock.Heading("a", 1, 0, 1), image, NovelBlock.Quote("b", 2, 3),
            NovelBlock.Paragraph("c\nd", 4, 7), NovelBlock.Paragraph("e", 8, 9),
        )
        val doc = NovelDocument(blocks, "a\nb\nc\nd\ne")
        val result = converter.convert(doc, 1)
        assertEquals(listOf("a\nb", "c\nd", "e"), calls)
        assertSame(image, result.blocks[1])
        assertEquals(NovelBlock.Heading("A", 1, 0, 1), result.blocks[0])
        assertEquals(NovelBlock.Quote("B", 2, 3), result.blocks[2])
        assertEquals(NovelBlock.Paragraph("C\nD", 4, 7), result.blocks[3])
        assertSame(result, converter.convert(doc, 1))
    }

    @Test
    fun separatorMismatchFallsBackAndCancelledConversionDoesNotPoisonCache() {
        val doc = NovelDocument(listOf(NovelBlock.Paragraph("a"), NovelBlock.Quote("b")), "a\nb")
        val converter = ReaderDocumentConverter { text, _ -> text.replace("\n", "").uppercase() }
        var checks = 0
        assertThrows(CancellationException::class.java) {
            converter.convert(doc, 1) { if (++checks == 2) throw CancellationException() }
        }
        assertEquals(listOf("A", "B"), converter.convert(doc, 1).blocks.map { it.displayText() })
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
        val source = NovelDocument(listOf(NovelBlock.Paragraph("字", 0, 1), image), "字")
        val converter = ReaderDocumentConverter { text, _ -> text.repeat(2) }
        val result = converter.convert(source, 1)
        assertEquals("字", result.fullText)
        assertEquals(1, result.textLength)
        assertEquals(NovelBlock.Paragraph("字字", 0, 1), result.blocks.first())
        assertSame(image, result.blocks.last())
        assertSame(source, converter.convert(source, 0))
    }

    @Test
    fun cacheIsScopedToTheCurrentDocumentAndMode() {
        val converter = ReaderDocumentConverter { text, mode -> text + mode }
        fun document(text: String) = NovelDocument(listOf(NovelBlock.Quote(text)), text)
        val first = document("甲")
        val simplified = converter.convert(first, 2)
        assertEquals(NovelBlock.Quote("甲1"), converter.convert(first, 1).blocks.single())
        assertSame(simplified, converter.convert(first, 2))
        assertEquals(NovelBlock.Quote("乙2"), converter.convert(document("乙"), 2).blocks.single())
    }
}
