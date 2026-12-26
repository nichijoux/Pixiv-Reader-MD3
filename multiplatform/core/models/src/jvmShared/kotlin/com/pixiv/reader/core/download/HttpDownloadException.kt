package com.pixiv.reader.core.download

import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class RateLimitSource { APP_API, WEB_API, IMAGE_CDN }

class HttpDownloadException(
    val code: Int,
    val retryAfterMs: Long? = null,
    val source: RateLimitSource = RateLimitSource.IMAGE_CDN,
    message: String = "HTTP $code",
) : IOException(message)

fun parseRetryAfterHeaderMs(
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
