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

// 按归一后的作品类型和 ID 比较历史。分开读取两张表，避免稍后再看与同名浏览记录相互覆盖。
class BackupImport(doc: LocalBackupDocument) {
    val preferences = doc.preferences
    val history = doc.browseHistory.orEmpty().mapNotNull { it.validHistory() }
    val later = doc.readLater.orEmpty().mapNotNull { it.validLater() }
    val searches = doc.searchHistory.orEmpty().mapNotNull { it.validSearch() }
    val positions = doc.readingProgress.orEmpty().mapNotNull { it.validProgress() }

    fun historySince(local: Map<Pair<String, Long>, Long>) =
        history.newerRecords(local, { requireNotNull(it.targetType).storedKey(it.targetId) }, { it.viewedAt })

    fun laterSince(local: Map<Pair<String, Long>, Long>) =
        later.newerRecords(local, { requireNotNull(it.targetType).storedKey(it.targetId) }, { it.addedAt })

    fun searchesSince(local: Map<String, Long>) =
        searches.newerRecords(local, { requireNotNull(it.keyword) }, { it.searchedAt })

    fun positionsSince(local: Map<Long, Long>) =
        positions.newerRecords(local, { it.novelId }, { it.updatedAt }, replaceOnEqual = true)
}

fun <T> List<T>.latestStoredTimes(key: (T) -> Pair<String, Long>, stamp: (T) -> Long) =
    groupingBy(key).fold(Long.MIN_VALUE) { latest, row -> maxOf(latest, stamp(row)) }
