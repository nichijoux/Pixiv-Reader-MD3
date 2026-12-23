package com.pixiv.reader.core.common.model

/** 字段名与历史/下载 payloadJson 的 Gson 序列化绑定，勿改名。 */
data class NovelCardData(
    val id: Long,
    val title: String,
    val coverUrl: String?,
    val authorId: Long,
    val authorName: String,
    val authorAvatarUrl: String?,
    val publishDate: String?,
    val seriesTitle: String?,
    val seriesId: Long? = null,
    val favoriteCount: Int,
    val wordCount: Int,
    val tags: List<String> = emptyList(),
    val isFavorite: Boolean = false,
    val serverMuted: Boolean = false,
    val isR18: Boolean = false,
    val isAi: Boolean = false,
)
