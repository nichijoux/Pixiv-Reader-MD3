package com.pixiv.reader.core.common.model

data class BatchPage<T>(
    val items: List<T>,
    val nextUrl: String?,
    val collected: Int,
    val stalled: Boolean,
)

fun eligibleBatchItem(
    id: Long,
    authorId: Long?,
    requestedAuthor: Long,
    allowedType: Boolean,
    unavailable: Boolean,
    adult: Boolean,
    excludeR18: Boolean,
): Boolean = id > 0 && requestedAuthor > 0 && (authorId == null || authorId == requestedAuthor) &&
    allowedType && !unavailable && (!excludeR18 || !adult)

/** 限额按过滤、去重后的数量计算。只在需要继续扫描时判断游标是否停滞。 */
inline fun <T, R : Any> collectBatchPage(
    maxPerCategory: Int,
    collectedInPhase: Int,
    currentUrl: String?,
    rawNextUrl: String?,
    visitedUrls: Set<String>,
    items: List<T>,
    mapItem: (T) -> R?,
): BatchPage<R> {
    val remaining = if (maxPerCategory > 0) (maxPerCategory - collectedInPhase).coerceAtLeast(0) else null
    val accepted = mutableListOf<R>()
    var collected = collectedInPhase
    for (item in items) {
        if (remaining != null && accepted.size >= remaining) break
        val mapped = mapItem(item) ?: continue
        accepted += mapped
        collected++
    }
    val reachedLimit = maxPerCategory > 0 && collected >= maxPerCategory
    val normalizedNext = rawNextUrl?.takeIf { it.isNotBlank() }
    val next = normalizedNext.takeUnless { reachedLimit }
    return BatchPage(accepted, next, collected, next != null && (next == currentUrl || next in visitedUrls))
}
