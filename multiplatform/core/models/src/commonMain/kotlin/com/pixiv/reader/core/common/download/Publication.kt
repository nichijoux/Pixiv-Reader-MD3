package com.pixiv.reader.core.common.download

private val reservedName = Regex("""(?:con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³])""", RegexOption.IGNORE_CASE)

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

// 宿主在尝试时才独占创建或移动文件。检查之后发生重名也要继续选名，绝不覆盖目标。
inline fun <T : Any> publishAvailable(
    name: String,
    novelId: Long? = null,
    attempt: (String) -> T?,
): T? {
    for (collision in 0..9999) {
        val result = attempt(publicationName(name, collision, novelId))
        if (result != null) return result
    }
    return null
}

// 回滚仅处理本次预留的输出，清理自身失败时保留导致发布中断的第一条异常。
inline fun <T> publishOrRollback(
    publish: () -> T,
    rollback: () -> Unit,
): T = try {
    publish()
} catch (e: Exception) {
    runCatching(rollback)
    throw e
}
