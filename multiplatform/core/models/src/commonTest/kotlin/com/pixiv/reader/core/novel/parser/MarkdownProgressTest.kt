package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.novel.model.NovelBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarkdownProgressTest {
    @Test fun pickedImageChangesAgreeWithDownloadedTextAcrossLineEndings() {
        val lines = listOf(
            "# 第一章", "> 引用", "----", "😀", "![未结束](a", " ![缩进](x)", "正文![](x)",
            "![](data:image/jpeg;base64,AA==)", "![  ](data:image/png,a)", "![图](data:image/png,b)",
            "![](file:///a)", "![图](https://example.invalid/a)", "![](x](data:image/png,a)",
        )
        for (first in lines) for (last in lines) {
            val text = "$first\r\n中\r$last\n末"
            val saved = MarkdownNovelParser.parse(text)
            var changed = false
            val picked = MarkdownNovelParser.parse(text, imagesAsText = true) { changed = true }
            assertEquals(saved.fullText != picked.fullText, changed, text)
            assertTrue(picked.blocks.none { it is NovelBlock.Image }, text)
            assertEquals(picked.fullText.length, picked.blocks.last().endChar, text)
        }
    }
}
