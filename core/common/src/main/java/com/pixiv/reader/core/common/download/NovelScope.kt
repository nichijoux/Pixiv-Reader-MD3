package com.pixiv.reader.core.common.download

import com.google.gson.JsonParser
import java.security.MessageDigest

const val LEGACY_PARTIAL_SCOPE = "partial"

// 导出以系列目录排序；同一组选章不因点选顺序或重复 ID 生成多份记录。
fun novelScopeKey(seriesId: Long?, chapterIds: List<Long>?): String = when {
    seriesId == null || seriesId <= 0L -> ""
    chapterIds.isNullOrEmpty() -> "series"
    else -> "partial_${selectionDigest(seriesId, chapterIds.distinct().sorted())}"
}

fun selectionDigest(seriesId: Long, orderedIds: List<Long>): String {
    val selection = orderedIds.joinToString(",", prefix = "$seriesId:")
    return MessageDigest.getInstance("SHA-256").digest(selection.toByteArray()).toHexString()
}

fun partialSelection(series: Long?, scope: String, payload: String?): List<Long>? {
    if (series == null || series <= 0) return null
    val ids = retryChapterIds(payload) ?: return null
    if (scope == LEGACY_PARTIAL_SCOPE) return ids
    return ids.takeIf { matchesChapters(scope, ids, { id -> id }) { novelScopeKey(series, it) } }
}

// 分册清单不可用时保留失败记录，避免空清单退化成整系列下载。
fun retryChapterIds(payload: String?): List<Long>? {
    if (payload == null) return null
    return runCatching {
        val ids = JsonParser.parseString(payload).asJsonObject.getAsJsonArray("chapterIds")
        ids.map {
            val number = it.asJsonPrimitive
            require(number.isNumber)
            number.asString.toLong().also { id -> require(id > 0L) }
        }.takeIf { it.isNotEmpty() }
    }.getOrNull()
}
