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

// 词组转换偶尔改变长度。按段内比例映回原文，防止下一段起点落在上一行结束位置之前。
internal fun NovelBlock.originalOffset(displayOffset: Int, displayLength: Int): Int {
    val length = endChar - startChar
    if (length <= 0 || length == displayLength) return startChar + displayOffset
    if (displayLength == 0) return startChar
    return startChar + (displayOffset.toLong() * length / displayLength).toInt()
}

internal fun NovelBlock.displayText(): String = when (this) {
    is NovelBlock.Paragraph -> text
    is NovelBlock.Quote -> text
    is NovelBlock.Heading -> text
    else -> error("Expected text block")
}

private fun NovelBlock.withDisplayText(value: String): NovelBlock = when (this) {
    is NovelBlock.Paragraph -> if (value == text) this else copy(text = value)
    is NovelBlock.Heading -> if (value == text) this else copy(text = value)
    is NovelBlock.Quote -> if (value == text) this else copy(text = value)
    else -> this
}
