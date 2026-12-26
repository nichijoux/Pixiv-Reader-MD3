package com.pixiv.reader.core.common.format

import com.pixiv.reader.core.datastore.SettingsSnapshot

private val invalidFileNameChars = Regex("""[\\/:*?"<>|\r\n]""")

fun sanitizeFileName(name: String): String =
    name.replace(invalidFileNameChars, "_")
        .trim { it.isWhitespace() || it == '.' }
        .take(80)
        .trimEnd { it.isWhitespace() || it == '.' }
        .ifBlank { "novel" }

/**
 * 按模板渲染小说导出文件名（不含扩展名），缺失字段替换为空串（`{series}` 不回退其它字段），
 * `{date}` 取 ISO 前 10 位；渲染为空时回退 [fallbackTemplate] 后再做非法字符清洗。
 */
fun renderNovelFileName(
    template: String,
    title: String,
    author: String?,
    id: Long,
    seriesTitle: String?,
    publishDate: String? = null,
    favoriteCount: Int? = null,
    fallbackTemplate: String = NovelFileNameTemplate.DEFAULT_SINGLE,
): String {
    val series = seriesTitle.orEmpty()
    fun render(tpl: String): String = tpl
        .replace(NovelFileNameTemplate.TITLE, title)
        .replace(NovelFileNameTemplate.AUTHOR, author.orEmpty())
        .replace(NovelFileNameTemplate.ID, id.toString())
        .replace(NovelFileNameTemplate.SERIES, series)
        .replace(NovelFileNameTemplate.DATE, publishDate?.take(10).orEmpty())
        .replace(NovelFileNameTemplate.FAV_COUNT, favoriteCount?.toString().orEmpty())

    val rendered = render(template)
    return if (rendered.isBlank()) {
        sanitizeFileName(render(fallbackTemplate))
    } else {
        sanitizeFileName(rendered)
    }
}

fun SettingsSnapshot.renderNovelExportName(
    title: String,
    author: String?,
    id: Long,
    seriesTitle: String?,
    publishDate: String?,
    favoriteCount: Int?,
    seriesExport: Boolean,
    extension: String,
): String {
    val template = if (seriesExport) seriesTemplate else novelTemplate
    val fallback = if (seriesExport) NovelFileNameTemplate.DEFAULT_SERIES else NovelFileNameTemplate.DEFAULT_SINGLE
    val name = renderNovelFileName(template, title, author, id, seriesTitle, publishDate, favoriteCount, fallback)
    return "$name.$extension"
}
