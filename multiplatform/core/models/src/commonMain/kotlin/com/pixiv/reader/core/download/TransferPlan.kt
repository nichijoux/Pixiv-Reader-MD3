package com.pixiv.reader.core.download

private val partial = Regex("""bytes\s+(\d+)\s*-\s*(\d+)\s*/\s*(\d+|\*)""", RegexOption.IGNORE_CASE)
private val unsatisfied = Regex("""bytes\s+\*\s*/\s*(\d+)""", RegexOption.IGNORE_CASE)

data class PartialContentRange(val start: Long, val end: Long, val total: Long?)

fun parsePartialContentRange(contentRange: String?): PartialContentRange? {
    val fields = partial.matchEntire(contentRange?.trim() ?: return null)?.groupValues ?: return null
    val start = fields[1].toLongOrNull() ?: return null
    val end = fields[2].toLongOrNull() ?: return null
    if (end < start) return null
    val total = if (fields[3] == "*") null else fields[3].toLongOrNull()?.takeIf { it > end } ?: return null
    return PartialContentRange(start, end, total)
}

fun parseUnsatisfiedTotalLength(contentRange: String?): Long? =
    unsatisfied.matchEntire(contentRange.orEmpty().trim())?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }

enum class TransferFailure { RATE_LIMIT, PERMANENT, TEMPORARY }

fun transferFailure(code: Int?, image: Boolean = true): TransferFailure = when {
    code == 429 || code == 503 -> TransferFailure.RATE_LIMIT
    code == 404 || code == 410 || (image && code == 403) -> TransferFailure.PERMANENT
    else -> TransferFailure.TEMPORARY
}

sealed interface TransferPlan {
    data object Reuse : TransferPlan
    data object Restart : TransferPlan
    data class Reject(val cause: TransferFailure) : TransferPlan

    // 分段完整和文件完整是两个条件。有效前缀可以续传，但不能提前发布。
    data class Body(val start: Long, val total: Long, val expected: Long, val partial: Boolean) : TransferPlan {
        val finalSegment get() = total < 0 || expected == total - start
        fun fits(received: Long, next: Long) =
            received >= 0 && next >= 0 && (expected < 0 || next <= expected - received)
        fun complete(received: Long) = received > 0 && finalSegment && (expected < 0 || received == expected)
    }
}

fun transferPlan(code: Int, existing: Long, contentRange: String?, length: Long): TransferPlan {
    require(existing >= 0)
    return when (code) {
        200 -> TransferPlan.Body(0, length, length, partial = false)
        206 -> {
            val range = parsePartialContentRange(contentRange) ?: return TransferPlan.Restart
            val total = range.total ?: return TransferPlan.Restart
            if (range.start != existing) return TransferPlan.Restart
            val expected = range.end - range.start + 1
            if (length >= 0 && length != expected) return TransferPlan.Reject(TransferFailure.TEMPORARY)
            TransferPlan.Body(existing, total, expected, partial = true)
        }
        416 -> if (existing > 0 && existing == parseUnsatisfiedTotalLength(contentRange)) TransferPlan.Reuse
            else TransferPlan.Restart
        else -> TransferPlan.Reject(transferFailure(code))
    }
}

fun downloadPages(available: Int, expected: Int, single: Int?): IntRange {
    // 旧卡片可能压缩了缺页。即使单个下标没有越界，也不能将后续页错当成选中的页。
    require(available > 0 && available >= expected)
    if (single == null) return 0 until available
    require(single in 0 until available)
    return single..single
}
