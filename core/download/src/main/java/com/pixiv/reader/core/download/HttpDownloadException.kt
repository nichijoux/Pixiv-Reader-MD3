package com.pixiv.reader.core.download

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
        return if (seconds in 0..Long.MAX_VALUE / 1000L) seconds * 1000L else null
    }
    return runCatching {
        val targetMs = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
        (targetMs - nowMs).coerceAtLeast(0L)
    }.getOrNull()
}
