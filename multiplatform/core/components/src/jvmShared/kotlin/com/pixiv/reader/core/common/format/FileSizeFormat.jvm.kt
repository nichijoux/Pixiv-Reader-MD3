package com.pixiv.reader.core.common.format

import java.util.Locale

/** 固定 US 单位（语言中性），不随 locale 变化；非正输入返回空串（无大小不展示）。 */
actual fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return ""
    val kb = bytes / 1024.0
    return when {
        kb >= 1024 * 1024 -> String.format(Locale.US, "%.1f GB", kb / (1024 * 1024))
        kb >= 1024 -> String.format(Locale.US, "%.1f MB", kb / 1024)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}
