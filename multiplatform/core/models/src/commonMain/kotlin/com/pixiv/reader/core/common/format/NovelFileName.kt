package com.pixiv.reader.core.common.format

import com.pixiv.reader.core.datastore.SettingsSnapshot

// 模板可以清洗，发布时遇到路径字符必须直接拒绝，避免悄悄改变目的地。
internal fun String.cleanFileCharacters(rejectInvalid: Boolean = false): String {
    var cleaned: StringBuilder? = null
    for (index in indices) {
        when (val char = this[index]) {
            '\\', '/', ':', '*', '?', '"', '<', '>', '|' -> require(!rejectInvalid)
            else -> if (!char.isISOControl()) continue
        }
        if (cleaned == null) cleaned = StringBuilder(this)
        cleaned[index] = '_'
    }
    return cleaned?.toString() ?: this
}

internal fun String.filePrefix(limit: Int): String =
    take(if (length > limit && getOrNull(limit - 1)?.isHighSurrogate() == true) limit - 1 else limit)

// 只展开模板本身的字段，作者、标题等值可能包含同名花括号。
internal fun String.expandFileName(
    title: String, author: String?, id: Long, date: String?, favorites: Int?,
    series: String? = null, page: String? = null, authorId: Long? = null,
): String {
    if ('{' !in this) return this
    val template = this
    var start = -1
    var copied = 0
    return buildString(minOf(80, template.length) + minOf(80, title.length)) {
        for (index in template.indices) {
            val char = template[index]
            if (char == '{') start = index
            if (char != '}' || start < 0) continue
            val from = start
            append(template, copied, from)
            fun field(key: String) = key.length == index + 1 - from && template.startsWith(key, from)
            when {
                field(NovelFileNameTemplate.TITLE) -> append(title)
                field(NovelFileNameTemplate.AUTHOR) -> append(author.orEmpty())
                field(NovelFileNameTemplate.ID) -> append(id)
                field(NovelFileNameTemplate.DATE) -> if (date != null) append(date, 0, minOf(10, date.length))
                field(NovelFileNameTemplate.FAV_COUNT) -> if (favorites != null) append(favorites)
                page == null && field(NovelFileNameTemplate.SERIES) -> append(series.orEmpty())
                page != null && field(IllustFileNameTemplate.PAGE) -> append(page)
                page != null && field(IllustFileNameTemplate.AUTHOR_ID) -> if (authorId != null && authorId > 0) append(authorId)
                else -> append(template, from, index + 1)
            }
            copied = index + 1
            start = -1
        }
        append(template, copied, template.length)
    }
}

fun sanitizeFileName(name: String): String =
    name.cleanFileCharacters()
        .trim { it.isWhitespace() || it == '.' }
        .filePrefix(80)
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
    fun render(tpl: String) = tpl.expandFileName(title, author, id, publishDate, favoriteCount, series = seriesTitle)
    return sanitizeFileName(render(template).ifBlank { render(fallbackTemplate) })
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
