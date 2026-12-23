package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.database.entity.DownloadEntryEntity

interface IllustDownloadLauncher {
    suspend fun enqueue(entry: DownloadEntryEntity, ownerUid: Long, pageIndex: Int? = null): Boolean
}

data class IllustBatchEnqueueResult(
    val enqueued: Int,
    val skippedAlreadyDone: Int,
)
