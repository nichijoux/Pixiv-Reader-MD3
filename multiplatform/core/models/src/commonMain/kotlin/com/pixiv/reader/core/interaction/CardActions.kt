package com.pixiv.reader.core.interaction

/** 仅作品 ID 能构造 Pixiv 链接。下载条目的本地入口保留复制、分享、稍后再看与屏蔽。 */
class WorkActions private constructor(
    val key: String,
    val url: String,
    val canBookmark: Boolean,
    val canDownload: Boolean,
) {
    fun share(title: String?) = if (title.isNullOrBlank()) url else "$title\n$url"

    companion object {
        fun forWork(type: String, id: Long, localOnly: Boolean, signedIn: Boolean = true): WorkActions? {
            if (id <= 0L) return null
            val remote = !localOnly && signedIn
            val url = when (type) {
                "novel" -> "https://www.pixiv.net/novel/show.php?id=$id"
                "illust" -> "https://www.pixiv.net/artworks/$id"
                else -> return null
            }
            return WorkActions("$type:$id", url, remote, remote && type == "illust")
        }
    }
}

sealed class FilterTarget(val key: String) {
    class Work(val work: String) : FilterTarget("work:$work")
    class Author(val id: Long, val name: String? = null) : FilterTarget("user:$id")
    class Tag(val label: String) : FilterTarget("tag:${label.trim().lowercase()}")
    class Comment(val rule: String) : FilterTarget("comment:${rule.trim()}")
    data object AllTags : FilterTarget("tags")
}

interface LibraryActions {
    fun refreshFilters()
    suspend fun filter(target: FilterTarget, enabled: Boolean): LocalResult?
    suspend fun <T> restoreBackup(restore: suspend () -> T): T
}

class LocalResult(val count: Int = 1, val undo: suspend () -> Unit)

fun <T> List<T>.removal(restore: suspend (List<T>) -> Unit): LocalResult? =
    if (isEmpty()) null else LocalResult(size) { restore(this) }
