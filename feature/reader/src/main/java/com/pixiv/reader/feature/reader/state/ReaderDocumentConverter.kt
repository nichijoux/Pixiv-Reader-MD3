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
    fun convert(document: NovelDocument, mode: Int): NovelDocument {
        if (mode == 0) return document
        if (source !== document) {
            variants.clear()
            source = document
        }
        return variants.getOrPut(mode) { convertDocument(document, mode) }
    }

    // 仅转换显示文字，保留原文和字符区间，避免阅读进度与搜索锚点漂移。
    private fun convertDocument(document: NovelDocument, mode: Int): NovelDocument {
        val newBlocks = document.blocks.map { block ->
            when (block) {
                is NovelBlock.Paragraph -> block.copy(text = convertText(block.text, mode))
                is NovelBlock.Heading -> block.copy(text = convertText(block.text, mode))
                is NovelBlock.Quote -> block.copy(text = convertText(block.text, mode))
                else -> block
            }
        }
        return document.copy(blocks = newBlocks)
    }
}
