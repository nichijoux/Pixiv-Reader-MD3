package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument

/** 下载管理页导出文件的应用内直接阅读入口。 */
object TxtNovelParser {

    fun parse(text: String): NovelDocument {
        // 先在原文上略过行尾空白，保留行首缩进。大文件不同时持有全部原始行和裁剪后的副本。
        val raw = sequence {
            var from = 0
            while (from < text.length) {
                val next = text.indexOf('\n', from).let { if (it < 0) text.length else it }
                var end = next
                while (end > from && text[end - 1].isWhitespace()) end--
                if (end > from) yield(NovelBlock.Paragraph(text.substring(from, end)))
                from = next + 1
            }
        }
        return NovelDocument.fromBlocks(raw.asIterable())
    }
}
