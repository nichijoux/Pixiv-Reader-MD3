package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument

// null 范围表示整本。明确的空选区、失效 ID 和缺章都不能退化为整本或残缺交集。
fun <T> planExportChapters(
    catalog: List<T>,
    selected: Collection<Long>?,
    id: (T) -> Long,
): List<T>? {
    if (catalog.isEmpty() || selected?.isEmpty() == true) return null
    val remaining = selected?.toMutableSet()
    val seen = HashSet<Long>()
    val ordered = ArrayList<T>()
    for (chapter in catalog) {
        val key = id(chapter)
        if (key <= 0L) return null
        if (remaining != null) {
            if (remaining.remove(key)) ordered += chapter
        } else {
            if (!seen.add(key)) return null
            ordered += chapter
        }
    }
    return ordered.takeIf { remaining.isNullOrEmpty() }
}

// 断点可能在写入中途被中断。逐块比对，避免再拼一份长篇正文。
fun NovelDocument.isCompleteChapter(): Boolean {
    if (blocks.isEmpty() || textLength != fullText.length) return false
    var offset = 0
    var first = true
    for (block in blocks) {
        val text = when (block) {
            is NovelBlock.Paragraph -> block.text
            is NovelBlock.Heading -> block.text
            is NovelBlock.Quote -> block.text
            else -> continue
        }
        if (!first && fullText.getOrNull(offset++) != '\n') return false
        if (!fullText.regionMatches(offset, text, 0, text.length)) return false
        offset += text.length
        first = false
    }
    return offset == fullText.length
}
