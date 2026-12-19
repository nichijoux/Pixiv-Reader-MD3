package com.pixiv.reader.feature.reader.state

import android.content.Context
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.zqc.opencc.android.lib.ChineseConverter
import com.zqc.opencc.android.lib.ConversionType

internal class ReaderDocumentConverter(
    private val convertText: (String, Int) -> String,
) {
    constructor(context: Context) : this({ text, mode ->
        val type = if (mode == 1) ConversionType.S2T else ConversionType.T2S
        runCatching { ChineseConverter.convert(text, type, context) }.getOrDefault(text)
    })

    private var source: NovelDocument? = null
    private val variants = mutableMapOf<Int, NovelDocument>()

    @Synchronized
    fun convert(document: NovelDocument, mode: Int, checkActive: () -> Unit = {}): NovelDocument {
        if (mode == 0) return document
        if (source !== document) {
            variants.clear()
            source = document
        }
        return variants.getOrPut(mode) { convertDocument(document, mode, checkActive) }
    }

    // 仅转换显示文字，保留原文和字符区间，避免阅读进度与搜索锚点漂移。
    private fun convertDocument(document: NovelDocument, mode: Int, checkActive: () -> Unit): NovelDocument {
        val blocks = document.blocks.toMutableList()
        val indices = ArrayList<Int>()
        val batch = StringBuilder()

        // 短段合并以减少 OpenCC 调用，分隔符未原样保留时逐段回退。
        fun flush() {
            if (indices.isEmpty()) return
            checkActive()
            val lines = convertText(batch.toString(), mode).split('\n')
            indices.forEachIndexed { line, index ->
                val block = blocks[index]
                val converted = if (lines.size == indices.size) lines[line] else {
                    checkActive()
                    convertText(block.displayText(), mode)
                }
                blocks[index] = block.withDisplayText(converted)
            }
            indices.clear()
            batch.clear()
        }

        for ((index, block) in document.blocks.withIndex()) {
            if (!block.isTextBlock) continue
            val text = block.displayText()
            val standalone = text.length >= CONVERSION_CHUNK_SIZE || '\n' in text
            if (standalone || batch.length + text.length >= CONVERSION_CHUNK_SIZE) flush()
            if (standalone) {
                checkActive()
                blocks[index] = block.withDisplayText(convertText(text, mode))
            } else {
                if (indices.isNotEmpty()) batch.append('\n')
                indices.add(index)
                batch.append(text)
            }
        }
        flush()
        checkActive()
        return document.copy(blocks = blocks)
    }
}

private const val CONVERSION_CHUNK_SIZE = 16_384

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
