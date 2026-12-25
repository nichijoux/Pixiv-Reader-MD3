package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.database.entity.DownloadStatus

fun ownsDownload(owner: Long, active: Long, currentSession: Boolean = true) =
    owner > 0L && owner == active && currentSession

fun downloadFormat(raw: String): String = when (raw) {
    "original" -> ""
    "md" -> "MARKDOWN"
    else -> raw.uppercase()
}

private fun chapterScope(scope: String): Boolean = scope.startsWith("chapters:") &&
    scope.substringAfter(':').splitToSequence(',').all { (it.toLongOrNull() ?: 0L) > 0L }
private val partialScope = Regex("""partial_[0-9a-f]{64}""")
private val bookFormats = setOf("TXT", "MARKDOWN", "EPUB", "DOCX", "PDF", "PIXIV")

// 判定只读宿主提供的范围。分册键由原来的宿主生成，不用展示字段反推持久键。
data class DownloadTarget(val type: String, val id: Long, val format: String, val scope: String) {
    val supported: Boolean get() = id > 0L && when (type) {
        "illust" -> format.isEmpty() && (scope.isEmpty() || pageNumber(scope) != null)
        "ugoira" -> (format == "MP4" || format == "GIF" || format == "ZIP") && scope.isEmpty()
        "novel" -> format in bookFormats &&
            (scope.isEmpty() || scope == "series" || scope == "partial" || partialScope.matches(scope))
        "series" -> format in bookFormats && (scope.isEmpty() || chapterScope(scope))
        else -> false
    }

    fun canRetry(status: String, managed: Boolean) =
        !managed && DownloadStatus.read(status) == DownloadStatus.FAILED && supported

    fun canCancel(status: String, managed: Boolean) =
        !managed && id > 0L && DownloadStatus.read(status)?.active == true

    fun canPublish(status: String, current: Boolean) =
        current && DownloadStatus.read(status) == DownloadStatus.DOWNLOADING && supported
}

class DownloadRow(
    val target: DownloadTarget,
    state: String,
    managed: Boolean,
    validSnapshot: Boolean = true,
) {
    val status = DownloadStatus.from(state)
    val cancelled = state == "cancelled"
    val canRetry = validSnapshot && target.canRetry(state, managed)
    val canCancel = target.canCancel(state, managed)
    val canRemove = !managed && DownloadStatus.read(state)?.active != true
}

fun matchesDownloadQuery(
    query: String,
    title: String?,
    author: String?,
    authorId: Long?,
    series: String?,
): Boolean = query.isEmpty() || title?.contains(query, true) == true || author?.contains(query, true) == true ||
    series?.contains(query, true) == true || (authorId != null && authorId > 0 && authorId.toString() == query)

fun pageScope(index: Int): String {
    require(index >= 0)
    return "page:$index"
}

fun pageNumber(scope: String): Int? = scope.removePrefix("page:").toIntOrNull()
    ?.takeIf { it >= 0 && scope == pageScope(it) }

// 同一键如仍有调度者，数据库显示失败也不能发起第二次下载。
fun mayEnqueue(status: String?, managed: Boolean, scheduled: Boolean, complete: Boolean): Boolean =
    !managed && !scheduled && !complete && (status == null || DownloadStatus.read(status) != null)
