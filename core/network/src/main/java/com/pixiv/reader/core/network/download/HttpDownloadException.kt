package com.pixiv.reader.core.network.download

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** 结构化 HTTP 下载异常：透传状态码与 Retry-After，供限流冷却与错误分级处理。 */
class HttpDownloadException(
    val code: Int,
    val retryAfterMs: Long? = null,
    val source: RateLimitSource = RateLimitSource.IMAGE_CDN,
    message: String = "HTTP $code",
) : IllegalStateException(message)

internal fun parseRetryAfterHeaderMs(
    raw: String?,
    nowMs: Long = System.currentTimeMillis(),
): Long? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    trimmed.toLongOrNull()?.let { seconds ->
        return if (seconds >= 0L) seconds * 1000L else null
    }
    return runCatching {
        val targetMs = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
        (targetMs - nowMs).coerceAtLeast(0L)
    }.getOrNull()
}

// 从 Content-Range（形如 bytes <star>/12345）提取服务端总字节数，无法解析返回 null。
internal fun parseUnsatisfiedTotalLength(contentRange: String?): Long? {
    val raw = contentRange?.trim() ?: return null
    val slashIndex = raw.lastIndexOf('/')
    if (slashIndex < 0 || slashIndex == raw.lastIndex) return null
    return raw.substring(slashIndex + 1).trim().toLongOrNull()?.takeIf { it > 0L }
}

internal data class PartialContentRange(
    val start: Long,
    val end: Long,
    val total: Long?,
)

// 解析 206 Content-Range（形如 bytes 100-199/200 或 bytes 100-199/<star>），用于校验续传起点一致。
internal fun parsePartialContentRange(contentRange: String?): PartialContentRange? {
    val raw = contentRange?.trim() ?: return null
    if (!raw.startsWith("bytes ", ignoreCase = true)) return null
    val body = raw.substring(6).trim()
    val slash = body.indexOf('/')
    if (slash <= 0 || slash == body.lastIndex) return null
    val rangePart = body.substring(0, slash).trim()
    val totalPart = body.substring(slash + 1).trim()
    val dash = rangePart.indexOf('-')
    if (dash <= 0 || dash == rangePart.lastIndex) return null
    val start = rangePart.substring(0, dash).trim().toLongOrNull() ?: return null
    val end = rangePart.substring(dash + 1).trim().toLongOrNull() ?: return null
    if (start < 0L || end < start) return null
    val total = if (totalPart == "*") null else totalPart.toLongOrNull()?.takeIf { it > end } ?: return null
    return PartialContentRange(start = start, end = end, total = total)
}
