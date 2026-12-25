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

// 重复 add 会改写现有公开性和标签，必须先确认当前会话尚未收藏。
suspend fun <V : Any> bookmarkUnknownIfAbsent(
    generation: () -> V?,
    isKnown: () -> Boolean,
    lookup: suspend () -> Boolean,
    markKnownBookmarked: () -> Unit,
    addBookmark: suspend () -> Unit,
) {
    val expected = generation() ?: return
    if (isKnown()) return
    val bookmarked = lookup()
    if (generation() != expected || isKnown()) return
    if (bookmarked) markKnownBookmarked() else addBookmark()
}
