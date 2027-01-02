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
    if (local.isEmpty()) return latest.values.toList()
    return buildList {
        for ((id, item) in latest) {
            val old = local[id]
            if (old == null || accepts(timestamp(item), old)) add(item)
        }
    }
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

    // 在宿主事务中按需读取旧时间戳。偏好最后提交，避免后续写表失败导致偏好单独生效。
    inline fun restore(
        cardTimes: (later: Boolean) -> Map<Pair<String, Long>, Long>,
        replaceCards: (later: Boolean, types: List<String>, ids: List<Long>) -> Unit,
        addHistory: (List<BackupHistoryItem>) -> Unit,
        addLater: (List<BackupReadLaterItem>) -> Unit,
        termTimes: () -> Map<String, Long>,
        addSearches: (List<BackupSearchHistoryItem>, existing: List<String>) -> Unit,
        mergePositions: (List<BackupReadingProgressItem>) -> Unit,
        applySettings: (PreferencesBackupSnapshot) -> Unit,
        ensureActive: () -> Unit = {},
    ) {
        if (history.isNotEmpty()) history.restoreCards(false, cardTimes(false), replaceCards, addHistory)
        ensureActive()
        if (later.isNotEmpty()) later.restoreCards(true, cardTimes(true), replaceCards, addLater)
        if (searches.isNotEmpty()) {
            val local = termTimes()
            val changed = searches.newerRecords(local, { requireNotNull(it.keyword) }, { it.searchedAt })
            if (changed.isNotEmpty()) addSearches(changed, changed.mapNotNull { it.keyword?.takeIf(local::containsKey) })
        }
        if (positions.isNotEmpty()) mergePositions(positions)
        ensureActive()
        preferences?.let { applySettings(it) }
    }
}

inline fun <T : BackupRecord> List<T>.restoreCards(
    later: Boolean,
    times: Map<Pair<String, Long>, Long>,
    remove: (Boolean, List<String>, List<Long>) -> Unit,
    insert: (List<T>) -> Unit,
) {
    val changed = newerRecords(times, { it.key }, { it.timestamp })
    if (changed.isEmpty()) return
    val existing = if (times.isEmpty()) emptyMap() else changed.asSequence()
        .map { it.key }.filter { it in times }.groupBy({ it.first }, { it.second })
    for ((type, ids) in existing) {
        // 为旧版 SQLite 的绑定参数上限留出其他条件的位置。
        for (keys in ids.chunked(500)) remove(later, StoredCategory.aliases(type), keys)
    }
    insert(changed)
}

inline fun <T> List<T>.mergeOnline(
    noinline id: (T) -> Long,
    noinline timestamp: (T) -> Long,
    read: (List<Long>) -> Map<Long, Long>,
    write: (List<T>) -> Unit,
) {
    // 同一本书在备份中可能重复，先取最后一个最新位置再分批查询，避免跨批次的旧值覆盖新值。
    val candidates = newerRecords(emptyMap(), id, timestamp, replaceOnEqual = true)
    for (batch in candidates.chunked(900)) {
        val times = read(batch.map(id))
        val changed = batch.filter { row -> (times[id(row)] ?: Long.MIN_VALUE) <= timestamp(row) }
        if (changed.isNotEmpty()) write(changed)
    }
}

fun <T> List<T>.latestStoredTimes(key: (T) -> Pair<String, Long>, stamp: (T) -> Long) =
    groupingBy(key).fold(Long.MIN_VALUE) { latest, row -> maxOf(latest, stamp(row)) }
