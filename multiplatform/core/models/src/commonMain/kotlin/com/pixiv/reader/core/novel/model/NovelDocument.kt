package com.pixiv.reader.core.novel.model

/**
 * fullText 把文本块按顺序以 `\n` 连接：阅读进度（字符级）以其偏移表示，官方 marker 按比例换算。
 */
data class NovelDocument(
    val blocks: List<NovelBlock>,
    val fullText: String,
    val textLength: Int = fullText.length,
) {
    companion object {
        val EMPTY = NovelDocument(blocks = emptyList(), fullText = "")

        fun fromBlocks(blocks: Iterable<NovelBlock>): NovelDocument {
            val text = StringBuilder()
            val ranged = blocks.withRanges(text)
            return NovelDocument(ranged, text.toString())
        }
    }
}

// 断点恢复已有原始全文，只重建区间。新文档在同一次遍历里拼接文本，空文本块也占一个换行。
private fun Iterable<NovelBlock>.withRanges(fullText: StringBuilder?): List<NovelBlock> {
    var offset = 0
    return map { block ->
        val text = block.text ?: return@map block
        val start = offset
        val end = start + text.length
        if (start > 0) fullText?.append('\n')
        fullText?.append(text)
        offset = end + 1
        when (block) {
            is NovelBlock.Paragraph -> block.copy(startChar = start, endChar = end)
            is NovelBlock.Heading -> block.copy(startChar = start, endChar = end)
            is NovelBlock.Quote -> block.copy(startChar = start, endChar = end)
            else -> block
        }
    }
}

fun assignCharRanges(raw: List<NovelBlock>): List<NovelBlock> = raw.withRanges(null)

fun buildFullText(blocks: List<NovelBlock>): String =
    blocks.asSequence().mapNotNull { it.text }.joinToString("\n")

fun NovelDocument.percentageAt(charOffset: Int): Int {
    if (textLength <= 0) return 0
    return (charOffset.coerceIn(0, textLength) * 100L / textLength).toInt()
}
