package com.pixiv.reader.core.common.format

object IllustFileNameTemplate {
    const val TITLE = "{title}"
    const val AUTHOR = "{author}"
    const val AUTHOR_ID = "{author_id}"
    const val ID = "{id}"
    const val PAGE = "{page}"
    const val DATE = "{date}"
    const val FAV_COUNT = "{favcount}"

    const val DEFAULT = "{title}_{id}_p{page}"

    /** 顺序即设置页插入按钮的展示顺序。 */
    val ALL = listOf(TITLE, AUTHOR, AUTHOR_ID, ID, PAGE, DATE, FAV_COUNT)
}

/** 从图片 URL 推断安全扩展名（默认 jpg）。 */
fun inferImageExtension(url: String?): String {
    val path = url?.substringBefore('?')?.substringBefore('#').orEmpty()
    val raw = path.substringAfterLast('.', "").lowercase()
    return when (raw) {
        "png", "jpg", "jpeg", "gif", "webp" -> if (raw == "jpeg") "jpg" else raw
        else -> "jpg"
    }
}

fun imageMimeTypeForExtension(extension: String): String = when (extension.lowercase()) {
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    else -> "image/jpeg"
}

private fun String.sanitizeFileSegment(): String =
    cleanFileCharacters().replace("..", "_").trim { it.isWhitespace() || it == '.' }

/** 清洗插画按画师分目录的子目录名，防止重名冲突与路径穿越。 */
fun renderIllustAuthorFolder(authorName: String?, authorId: Long?): String {
    val safeName = authorName?.sanitizeFileSegment()?.filePrefix(48).orEmpty().trimEnd { it.isWhitespace() || it == '.' }
    val validId = authorId?.takeIf { it > 0L }
    return when {
        safeName.isNotEmpty() && validId != null -> "${safeName}_$validId"
        safeName.isNotEmpty() -> safeName
        validId != null -> "user_$validId"
        else -> "unknown"
    }
}

/**
 * 按模板渲染插画下载文件名（不含扩展名）。
 * 若为多页作品（[pageCount] > 1）但模板未包含 `{page}`，自动追加 `_p{pageIndex + 1}` 防分页覆盖。
 */
fun renderIllustFileBaseName(
    template: String,
    title: String,
    author: String?,
    authorId: Long?,
    id: Long,
    pageIndex: Int,
    pageCount: Int,
    publishDate: String? = null,
    favoriteCount: Int? = null,
    fallbackTemplate: String = IllustFileNameTemplate.DEFAULT,
): String {
    val pageLabel = (pageIndex + 1).toString()
    fun render(tpl: String) = tpl.expandFileName(
        title, author, id, publishDate, favoriteCount, page = pageLabel, authorId = authorId,
    )

    val raw = render(template).takeUnless { it.isBlank() }
    val usedTemplate = if (raw == null) fallbackTemplate else template
    val base = raw ?: render(fallbackTemplate)
    val needsPageSuffix = pageCount > 1 && !usedTemplate.contains(IllustFileNameTemplate.PAGE)
    val sanitized = base.sanitizeFileSegment().ifBlank { "pixiv_$id" }
    return if (sanitized.length > 80) {
        val uniqueSuffix = "_$id" + if (pageCount > 1) "_p$pageLabel" else ""
        sanitized.filePrefix(80 - uniqueSuffix.length).trimEnd('_', '.', ' ') + uniqueSuffix
    } else if (needsPageSuffix) {
        val suffix = "_p$pageLabel"
        sanitized.filePrefix(80 - suffix.length) + suffix
    } else {
        sanitized
    }
}

fun renderIllustFileName(
    template: String,
    title: String,
    author: String?,
    authorId: Long?,
    id: Long,
    pageIndex: Int,
    pageCount: Int,
    publishDate: String? = null,
    favoriteCount: Int? = null,
    extension: String = "jpg",
): String {
    val base = renderIllustFileBaseName(
        template, title, author, authorId, id, pageIndex, pageCount, publishDate, favoriteCount,
    )
    val safeExt = extension.lowercase().ifBlank { "jpg" }
    return "$base.$safeExt"
}
