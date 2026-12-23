package com.pixiv.reader.core.ui.component.list

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** M3 DatePicker 契约为 UTC 零点，禁止用系统时区换算（否则 UTC+ 时区会高亮前一天）；格式非法返回 null。 */
actual fun parseDatePickerMillis(date: String): Long? = runCatching {
    LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}.getOrNull()

actual fun formatDatePickerMillis(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()

/** 按本地日期取昨天，再换成日期选择器规定的 UTC 零点。 */
actual fun yesterdayPickerMillis(): Long =
    LocalDate.now().minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
