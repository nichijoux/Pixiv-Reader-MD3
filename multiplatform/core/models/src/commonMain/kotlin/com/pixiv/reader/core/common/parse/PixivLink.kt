package com.pixiv.reader.core.common.parse

enum class PixivLinkType(val host: String) {
    NOVEL("novel"),
    SERIES("series"),
    MANGA_SERIES("manga_series"),
    ILLUST("illust"),
    USER("user"),
    TAG("tag"),
}

sealed interface OpenTarget {
    data class Reader(val id: Long) : OpenTarget
    data object Downloads : OpenTarget
}

data class PixivLink(
    val type: PixivLinkType,
    val id: Long,
    val tag: String? = null,
) : OpenTarget

fun parseNumericId(text: String): Long? = text.trim().toLongOrNull()?.takeIf { it > 0L }
