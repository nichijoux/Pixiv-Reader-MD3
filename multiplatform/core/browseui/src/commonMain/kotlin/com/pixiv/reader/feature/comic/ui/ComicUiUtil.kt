package com.pixiv.reader.feature.comic.ui

private val workPath = Regex("""(?:https://comic\.pixiv\.net)?/works/([0-9]+)/?""", RegexOption.IGNORE_CASE)
private val lineBreak = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val htmlTag = Regex("""<[^>]+>""")

/**
 * 从站内作品 URL 解析 id。v1 仅支持作品页直达：活动页等其它链接返回 null（点击忽略）。
 */
fun parseComicWorkId(url: String?): Long? =
    url?.substringBefore('?')?.substringBefore('#')?.let {
        workPath.matchEntire(it)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { id -> id > 0 }
    }

fun cleanComicDescription(html: String?): String =
    html.orEmpty()
        .replace(lineBreak, "\n")
        .replace(htmlTag, "")
        .trim()
