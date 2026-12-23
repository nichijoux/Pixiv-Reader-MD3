package com.pixiv.reader.feature.notification

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

actual fun notificationNow(): Long = System.currentTimeMillis()

actual fun notificationMillis(iso: String?): Long? = iso?.let {
    runCatching { OffsetDateTime.parse(it.trim()).toInstant().toEpochMilli() }.getOrNull()
}

actual fun notificationDate(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
