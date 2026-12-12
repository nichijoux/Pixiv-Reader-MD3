package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ReaderDocumentConverterTest {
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
