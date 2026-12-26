package com.pixiv.reader.shared

import com.pixiv.reader.core.novel.model.NovelDocument

data class Book(
    val title: String,
    val author: String,
    val document: NovelDocument,
    val seriesId: Long? = null,
    val cover: String? = null,
    val work: Work? = null,
    val sourceKey: String = "",
)

data class ReadingPlace(
    val novelId: Long,
    val sourceKey: String,
    val offset: Int,
    val title: String,
    val percentage: Int = 0,
    val coverUrl: String? = null,
    val seriesId: Long = 0,
    val chapterOrder: Int = 0,
)
