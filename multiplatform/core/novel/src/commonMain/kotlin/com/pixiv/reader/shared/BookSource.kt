package com.pixiv.reader.shared

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.model.assignCharRanges
import com.pixiv.reader.core.novel.model.buildFullText

data class Book(
    val title: String,
    val author: String,
    val document: NovelDocument,
    val seriesId: Long? = null,
    val cover: String? = null,
    val work: Work? = null,
)

interface BookSource {
    suspend fun read(id: Long, source: String, conversion: Int = 0): Book
}

/** 离线合订本需对标题和正文一起重新分配字符区间，图片不计入偏移。 */
fun combineChapters(chapters: List<Pair<String, NovelDocument>>): NovelDocument {
    val blocks = buildList {
        for ((title, document) in chapters) {
            add(NovelBlock.Heading(title, level = 1))
            addAll(document.blocks)
        }
    }
    return NovelDocument(assignCharRanges(blocks), buildFullText(blocks))
}
