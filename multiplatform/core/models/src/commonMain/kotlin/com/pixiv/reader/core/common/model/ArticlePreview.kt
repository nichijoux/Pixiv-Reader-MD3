package com.pixiv.reader.core.common.model

data class ArticlePreview(
    val id: Long,
    val title: String?,
    val thumbnail: String?,
    val category: String?,
    val published: String?,
    val link: String?,
)
