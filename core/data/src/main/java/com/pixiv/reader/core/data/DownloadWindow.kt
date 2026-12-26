package com.pixiv.reader.core.data

import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

typealias DownloadWindow = com.pixiv.reader.core.common.model.ListWindow<DownloadEntryEntity>

// 旧版小说作者可能只在 JSON 中。分块匹配，避免为了少数命中把全库快照常驻内存。
internal suspend fun searchDownloadWindow(
    first: List<DownloadEntryEntity>,
    chunkSize: Int,
    limit: Int,
    matches: (DownloadEntryEntity) -> Boolean,
    next: suspend (offset: Int) -> List<DownloadEntryEntity>,
): List<DownloadEntryEntity> {
    val found = linkedMapOf<DownloadTaskKey, DownloadEntryEntity>()
    val context = currentCoroutineContext()
    var rows = first
    var offset = 0
    while (rows.isNotEmpty()) {
        for (entry in rows) {
            context.ensureActive()
            if (matches(entry)) found[DownloadTaskKey(entry)] = entry
            if (found.size > limit) return found.values.toList()
        }
        if (rows.size < chunkSize) break
        offset += rows.size
        rows = next(offset)
    }
    return found.values.toList()
}
