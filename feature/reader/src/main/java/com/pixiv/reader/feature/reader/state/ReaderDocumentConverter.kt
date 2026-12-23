package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.util.ChineseScriptConverter

internal class ReaderDocumentConverter {
    private var source: NovelDocument? = null
    private val variants = mutableMapOf<Int, NovelDocument>()

    @Synchronized
    fun convert(document: NovelDocument, mode: Int, checkActive: () -> Unit = {}): NovelDocument {
        if (mode !in 1..2) return document
        if (source !== document) {
            variants.clear()
            source = document
        }
        return variants.getOrPut(mode) { convertDocument(document, mode, checkActive) }
    }

    // 仅转换显示文字，保留原文和字符区间，避免阅读进度与搜索锚点漂移。
    private fun convertDocument(document: NovelDocument, mode: Int, checkActive: () -> Unit): NovelDocument {
        val blocks = document.blocks.map { block ->
            if (!block.isTextBlock) return@map block
            checkActive()
            val text = block.displayText()
            val converted = if (mode == 1) {
                ChineseScriptConverter.toTraditional(text)
            } else {
                ChineseScriptConverter.toSimplified(text)
            }
            block.withDisplayText(converted)
        }
        checkActive()
        return document.copy(blocks = blocks)
    }
}

private fun NovelBlock.withDisplayText(value: String): NovelBlock = when (this) {
    is NovelBlock.Paragraph -> if (value == text) this else copy(text = value)
    is NovelBlock.Heading -> if (value == text) this else copy(text = value)
    is NovelBlock.Quote -> if (value == text) this else copy(text = value)
    else -> this
}
