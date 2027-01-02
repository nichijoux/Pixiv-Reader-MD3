package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.common.format.cleanFileCharacters

private val reservedName = Regex("""(?:con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³])""", RegexOption.IGNORE_CASE)

fun completeFile(bytes: Long, expected: Long? = null) =
    bytes > 0 && (expected == null || bytes == expected)

// 冲突只改最后一段的扩展名前缀。小说沿用按作品 ID 区分的旧文件名。
fun publicationName(name: String, collision: Int = 0, novelId: Long? = null): String {
    require(collision >= 0)
    val segment = name.cleanFileCharacters(rejectInvalid = true).trimEnd('.', ' ')
    require(segment.isNotBlank())
    var end = segment.indexOf('.').takeIf { it >= 0 } ?: segment.length
    while (end > 0 && segment[end - 1].isWhitespace()) end--
    val safe = if (end in 3..4 && reservedName.matches(segment.substring(0, end))) "_$segment" else segment
    return if (collision == 0 && safe.length <= 255 / 3) safe else collisionName(safe, collision, novelId)
}

@PublishedApi
internal fun collisionName(safe: String, collision: Int, novelId: Long?): String {
    val suffix = when {
        collision == 0 -> ""
        novelId == null -> " ($collision)"
        collision == 1 -> "_$novelId"
        else -> "_${novelId}_${collision - 1}"
    }
    val dot = safe.lastIndexOf('.').takeIf { it > 0 } ?: safe.length
    // 动图还会在 80 字的标题后追加作品编号。首个候选与重名候选都要给编号和扩展名留足空间。
    if (safe.length > (255 - suffix.length) / 3) {
        val bytes = safe.encodeToByteArray()
        if (bytes.size + suffix.length > 255) {
            val id = safe.lastIndexOf('_', dot - 1).takeIf {
                it > 0 && dot - it in 2..20 && safe.substring(it + 1, dot).toLongOrNull() != null
            } ?: dot
            var end = 255 - suffix.length - safe.substring(id).encodeToByteArray().size
            require(end >= 0)
            while (end > 0 && (bytes[end].toInt() and 0xc0) == 0x80) end--
            return bytes.decodeToString(endIndex = end) + safe.substring(id, dot) + suffix + safe.substring(dot)
        }
    }
    if (collision == 0) return safe
    return buildString(safe.length + suffix.length) {
        append(safe, 0, dot)
        append(suffix)
        append(safe, dot, safe.length)
    }
}

// 宿主在尝试时才独占创建或移动文件。检查之后发生重名也要继续选名，绝不覆盖目标。
inline fun <T : Any> publishAvailable(
    name: String,
    novelId: Long? = null,
    attempt: (String) -> T?,
): T? {
    val safe = publicationName(name)
    attempt(safe)?.let { return it }
    for (collision in 1..9999) {
        val result = attempt(collisionName(safe, collision, novelId))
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
