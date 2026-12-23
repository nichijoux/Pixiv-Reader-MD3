package com.pixiv.reader.feature.fanbox.ui

/** ISO 时间截断展示（`2026-08-01T12:34:56+09:00` → `2026-08-01 12:34`），入参异常原样返回。 */
internal fun formatFanboxDate(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return runCatching {
        val t = iso.indexOf('T')
        if (t <= 0) iso else "${iso.substring(0, t)} ${iso.substring(t + 1, minOf(t + 6, iso.length))}"
    }.getOrDefault(iso)
}
