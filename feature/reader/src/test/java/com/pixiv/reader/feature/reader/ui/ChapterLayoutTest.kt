package com.pixiv.reader.feature.reader.ui

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterLayoutTest {
    @Test
    fun `短篇只排一次`() {
        val doc = NovelDocument(listOf(NovelBlock.Paragraph("正文", 0, 2)), "正文")
        assertNull(initialReadingWindow(doc, 1))
        assertNull(initialReadingWindow(NovelDocument.EMPTY, 0))
    }

    @Test
    fun `首屏窗口优先覆盖原文锚点并保留图片与末尾`() {
        val text = "字".repeat(50)
        val blocks = (0 until 2000).map { NovelBlock.Paragraph(text, it * 51, it * 51 + 50) }
        val list = listOf(NovelBlock.Image("cover")) + blocks + NovelBlock.Image("end")
        val doc = NovelDocument(list, blocks.joinToString("\n") { it.text })
        assertEquals(list.first(), initialReadingWindow(doc, 0)!!.first())
        assertEquals(list.last(), initialReadingWindow(doc, doc.textLength)!!.last())
        val window = initialReadingWindow(doc, 51_022)!!
        assertTrue(window.size < 300)
        assertTrue(window.first().startChar < 51_022)
        assertTrue(window.last().endChar > 51_022)
        assertTrue(window.any { it === blocks[1000] })
    }

    @Test
    fun `转换长度变化时长段预览仍覆盖原文锚点`() {
        val original = "甲".repeat(30_000)
        val changed = NovelBlock.Paragraph("乙".repeat(60_000), 0, original.length)
        val doc = NovelDocument(listOf(changed), original)
        for (anchor in listOf(0, 10_001, 25_999, 30_000)) {
            val block = initialReadingWindow(doc, anchor)!!.single()
            assertTrue(anchor in block.startChar..block.endChar)
            assertTrue(block.endChar <= doc.textLength)
        }
    }

    @Test
    fun `超长单段截取不拆开代理对且保留引用样式与原始偏移`() {
        val text = "😊".repeat(30_000)
        val doc = NovelDocument(listOf(NovelBlock.Quote(text, 0, text.length)), text)
        for (anchor in listOf(0, 24_001, text.length)) {
            val quote = initialReadingWindow(doc, anchor)!!.single() as NovelBlock.Quote
            assertTrue(anchor in quote.startChar..quote.endChar)
            assertEquals(0, quote.startChar % 2)
            assertEquals(0, quote.endChar % 2)
            assertEquals(text.substring(quote.startChar, quote.endChar), quote.text)
        }
    }
}
