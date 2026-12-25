package com.pixiv.reader.feature.comic.state

private const val SEARCH_PAGE_SIZE = 30

data class ComicResultPage<T>(val items: List<T>, val next: String?)

fun comicSearchTerm(input: String, current: String, busy: Boolean): String? =
    input.trim().takeIf { it.isNotEmpty() && (!busy || it != current) }

// search/v2 没有服务端游标。按原始条目数判断尾页，成功后才发布下一页页号。
suspend fun <T : Any> comicResultPage(
    keyword: String,
    cursor: String?,
    fetch: suspend (String, Int) -> List<T?>,
): ComicResultPage<T> {
    require(keyword.isNotBlank())
    val number = if (cursor == null) 1 else {
        require(cursor.startsWith("page:"))
        cursor.substringAfter(':').toInt().also { require(it > 1) }
    }
    val items = fetch(keyword, number)
    val next = if (items.size >= SEARCH_PAGE_SIZE && number < Int.MAX_VALUE) "page:${number + 1}" else null
    return ComicResultPage(items.filterNotNull(), next)
}
