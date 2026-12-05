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

/** 清洗插画按画师分目录的子目录名，防止重名冲突与路径穿越。 */
fun renderIllustAuthorFolder(authorName: String?, authorId: Long?): String {
    val safeName = authorName
        ?.replace(Regex("""[\\/:*?"<>|\r\n]"""), "_")
        ?.replace("..", "_")
        ?.trim()
        ?.trim('.')
        ?.take(48)
        .orEmpty()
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
    val authorIdLabel = authorId?.takeIf { it > 0L }?.toString().orEmpty()
    fun render(tpl: String): String = tpl
        .replace(IllustFileNameTemplate.TITLE, title)
        .replace(IllustFileNameTemplate.AUTHOR, author.orEmpty())
        .replace(IllustFileNameTemplate.AUTHOR_ID, authorIdLabel)
        .replace(IllustFileNameTemplate.ID, id.toString())
        .replace(IllustFileNameTemplate.PAGE, pageLabel)
        .replace(IllustFileNameTemplate.DATE, publishDate?.take(10).orEmpty())
        .replace(IllustFileNameTemplate.FAV_COUNT, favoriteCount?.toString().orEmpty())

    val raw = render(template)
    val usedTemplate = if (raw.isBlank()) fallbackTemplate else template
    val base = if (raw.isBlank()) render(fallbackTemplate) else raw
    val needsPageSuffix = pageCount > 1 && !usedTemplate.contains(IllustFileNameTemplate.PAGE)
    val sanitized = base
        .replace(Regex("""[\\/:*?"<>|\r\n]"""), "_")
        .replace("..", "_")
        .trim()
        .trim('.')
        .ifBlank { "pixiv_$id" }
    return if (sanitized.length > 80) {
        val uniqueSuffix = "_$id" + if (pageCount > 1) "_p$pageLabel" else ""
        sanitized.removeSuffix(uniqueSuffix)
            .take((80 - uniqueSuffix.length).coerceAtLeast(0))
            .trimEnd('_', '.', ' ') + uniqueSuffix
    } else if (needsPageSuffix) {
        val suffix = "_p$pageLabel"
        sanitized.take((80 - suffix.length).coerceAtLeast(1)) + suffix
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
        template = template,
        title = title,
        author = author,
        authorId = authorId,
        id = id,
        pageIndex = pageIndex,
        pageCount = pageCount,
        publishDate = publishDate,
        favoriteCount = favoriteCount,
    )
    val safeExt = extension.lowercase().ifBlank { "jpg" }
    return "$base.$safeExt"
}
