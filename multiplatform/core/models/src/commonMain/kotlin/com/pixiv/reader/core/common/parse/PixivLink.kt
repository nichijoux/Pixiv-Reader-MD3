package com.pixiv.reader.core.common.parse

enum class PixivLinkType {
    NOVEL,
    SERIES,
    MANGA_SERIES,
    ILLUST,
    USER,
    TAG,
}

data class PixivLink(
    val type: PixivLinkType,
    val id: Long,
    val tag: String? = null,
)

fun parseNumericId(text: String): Long? = text.trim().toLongOrNull()?.takeIf { it > 0L }
