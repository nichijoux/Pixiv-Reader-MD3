package com.pixiv.reader.shared

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument

interface BookSource {
    suspend fun read(id: Long, source: String, conversion: Int = 0): Book
    suspend fun readForExport(id: Long): Book = read(id, "")

    fun convert(document: NovelDocument, mode: Int, checkActive: () -> Unit): NovelDocument = document
}

/** 离线合订本需对标题和正文一起重新分配字符区间，图片不计入偏移。 */
fun combineChapters(chapters: List<Pair<String, NovelDocument>>): NovelDocument {
    val blocks = buildList {
        for ((title, document) in chapters) {
            add(NovelBlock.Heading(title, level = 1))
            addAll(document.blocks)
        }
    }
    return NovelDocument.fromBlocks(blocks)
}
