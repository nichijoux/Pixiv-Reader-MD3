package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.novel.model.NovelBlock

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
