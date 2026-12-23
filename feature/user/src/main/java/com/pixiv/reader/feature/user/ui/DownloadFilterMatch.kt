package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.feature.user.data.matchesDownloadQuery

internal fun DownloadListFilter.select(entries: List<DownloadEntryEntity>): List<DownloadEntryEntity> {
    if (!active) return entries
    return entries.filter { entry ->
        val matchesStatus = queue.priority == null || downloadQueuePriority(entry.status) == queue.priority
        matchesStatus && (format == null || entry.format == format) && entry.matchesDownloadQuery(query)
    }
}

internal fun downloadQueuePriority(status: String): Int = when (DownloadStatus.from(status)) {
    DownloadStatus.PENDING, DownloadStatus.DOWNLOADING -> 0
    DownloadStatus.FAILED -> 1
    DownloadStatus.DONE -> 2
}
