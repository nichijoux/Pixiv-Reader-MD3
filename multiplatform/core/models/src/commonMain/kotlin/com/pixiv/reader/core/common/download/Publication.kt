package com.pixiv.reader.core.common.download

private val reservedName = Regex("""(?i)(?:con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³])""")

fun completeFile(bytes: Long, expected: Long? = null) =
    bytes > 0 && (expected == null || bytes == expected)

// 冲突只改最后一段的扩展名前缀。小说沿用按作品 ID 区分的旧文件名。
fun publicationName(name: String, collision: Int = 0, novelId: Long? = null): String {
    require(collision >= 0)
    val segment = name.map { if (it.isISOControl()) '_' else it }.joinToString("").trimEnd('.', ' ')
    require(segment.isNotBlank() && segment.none { it in "\\/:*?\"<>|" })
    val safe = if (reservedName.matches(segment.substringBefore('.').trimEnd())) "_$segment" else segment
    if (collision == 0) return safe
    val suffix = when {
        novelId == null -> " ($collision)"
        collision == 1 -> "_$novelId"
        else -> "_${novelId}_${collision - 1}"
    }
    val dot = safe.lastIndexOf('.').takeIf { it > 0 } ?: safe.length
    return safe.substring(0, dot) + suffix + safe.substring(dot)
}
