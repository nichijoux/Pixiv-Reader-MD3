package com.pixiv.reader.core.common.model

data class SeriesDetailInfo(
    val coverUrl: String?,
    val caption: String?,
    val isConcluded: Boolean?,
    val totalChars: Int = 0,
    val updatedAt: String? = null,
)
