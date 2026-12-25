package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.LocalFilters
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot

// 卡片与检索词遇到同一时间戳时保留本地，在线阅读进度沿用 v1 最后一条覆盖的约定。
fun <T, K> List<T>.newerRecords(
    local: Map<K, Long>,
    key: (T) -> K,
    timestamp: (T) -> Long,
    replaceOnEqual: Boolean = false,
): List<T> {
    fun accepts(incoming: Long, current: Long) = incoming > current || (replaceOnEqual && incoming == current)
    val latest = groupingBy(key).reduce { _, previous, next ->
        if (accepts(timestamp(next), timestamp(previous))) next else previous
    }
    return latest.filter { (id, item) -> local[id]?.let { accepts(timestamp(item), it) } ?: true }.values.toList()
}

fun String.storedKey(id: Long) = (StoredCategory.find(this)?.type ?: this) to id

fun BackupHistoryItem.validHistory(): BackupHistoryItem? {
    val type = targetType?.trim()?.takeIf { it.isNotEmpty() && targetId > 0 } ?: return null
    return copy(targetType = type, viewedAt = viewedAt.coerceAtLeast(0))
}

fun BackupReadLaterItem.validLater(): BackupReadLaterItem? {
    val type = targetType?.trim()?.takeIf { it.isNotEmpty() && targetId > 0 } ?: return null
    return copy(targetType = type, addedAt = addedAt.coerceAtLeast(0))
}

fun BackupSearchHistoryItem.validSearch(): BackupSearchHistoryItem? {
    val term = searchTerm(keyword) ?: return null
    return copy(keyword = term, searchedAt = searchedAt.coerceAtLeast(0))
}

fun BackupReadingProgressItem.validProgress(): BackupReadingProgressItem? {
    if (novelId <= 0) return null
    return copy(
        seriesId = seriesId.coerceAtLeast(0), chapterOrder = chapterOrder.coerceAtLeast(0),
        charOffset = charOffset.coerceAtLeast(0), percentage = percentage.coerceIn(0, 100),
        updatedAt = updatedAt.coerceAtLeast(0),
    )
}

private fun List<String?>?.rules() = orEmpty().filterNotNull()
    .flatMap { it.lines() }.map(String::trim).filter(String::isNotBlank)

fun LocalFilters.mergeBackup(incoming: PreferencesBackupSnapshot): LocalFilters {
    val names = users.toMutableMap()
    for (entry in incoming.blockedUsers.orEmpty().filterNotNull()) {
        val id = entry.substringBefore('|').trim().toLongOrNull()?.takeIf { it > 0 } ?: continue
        // 旧值只有 ID，名字中也可含有竖线。已存在的非空名字优先。
        if (names[id].isNullOrBlank()) names[id] = entry.substringAfter('|', "").trim()
    }
    return copy(
        works = works + incoming.blockedTargets.rules(),
        users = names,
        tags = (tags + incoming.mutedTags.rules()).distinctBy { it.lowercase() },
        commentRules = (commentRules + incoming.commentFilterRules.rules()).distinct(),
    )
}
