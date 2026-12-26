package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.database.entity.ExportOpenMethod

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
    // Room 批次以此键持久化去重。桌面扫描同样按实际产物区分同号插画、小说和格式。
    val artifactKey: String get() = when (type) {
        "illust" -> if (scope.isEmpty()) "illust:$id" else "illust:$id:$scope"
        "ugoira" -> "ugoira:$id:$format"
        else -> "$type:$id:$format:$scope"
    }

    val supported: Boolean get() = id > 0L && when (type) {
        "illust" -> format.isEmpty() && (scope.isEmpty() || pageNumber(scope) != null)
        "ugoira" -> (format == "MP4" || format == "GIF" || format == "ZIP") && scope.isEmpty()
        "novel" -> format in bookFormats &&
            (scope.isEmpty() || scope == "series" || scope == "partial" || partialScope.matches(scope))
        "series" -> format in bookFormats && (scope.isEmpty() || chapterScope(scope))
        else -> false
    }

    fun openMethod(published: Boolean, localBooks: Set<String> = emptySet()): ExportOpenMethod = when {
        !published -> ExportOpenMethod.NONE
        type == "illust" -> ExportOpenMethod.IN_APP
        type == "ugoira" -> ExportOpenMethod.SYSTEM
        format in localBooks -> ExportOpenMethod.IN_APP
        else -> ExportFormat.from(format)?.openMethod ?: ExportOpenMethod.NONE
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
    val managed: Boolean,
    validSnapshot: Boolean = true,
) {
    val rawState = state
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

fun imageTarget(id: Long, animation: String?, page: Int?, pageCount: Int): DownloadTarget {
    require(id > 0)
    if (animation != null) {
        require(page == null)
        return DownloadTarget("ugoira", id, animation, "").also { require(it.supported) }
    }
    require(page == null || pageCount <= 0 || page < pageCount)
    return DownloadTarget("illust", id, "", page?.let(::pageScope).orEmpty())
}

// 旧单页只在快照保存页码。显式范围与快照冲突时拒绝重试，不能退回整作。
fun checkedPage(scope: String, snapshotIndex: Int?): Int? {
    if (scope.isEmpty()) return snapshotIndex
    val index = requireNotNull(pageNumber(scope))
    require(snapshotIndex == null || snapshotIndex == index)
    return index
}

fun pageScope(index: Int): String {
    require(index >= 0)
    return "page:$index"
}

fun pageNumber(scope: String): Int? = scope.removePrefix("page:").toIntOrNull()
    ?.takeIf { it >= 0 && scope == pageScope(it) }

// 同一键如仍有调度者，数据库显示失败也不能发起第二次下载。
fun mayEnqueue(status: String?, managed: Boolean, scheduled: Boolean, complete: Boolean): Boolean =
    !managed && !scheduled && !complete && (status == null || DownloadStatus.read(status) != null)
