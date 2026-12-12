package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.database.entity.DownloadEntryEntity

interface IllustDownloadLauncher {
    suspend fun enqueue(entry: DownloadEntryEntity, ownerUid: Long, pageIndex: Int? = null): Boolean
}

data class IllustBatchEnqueueResult(
    val enqueued: Int,
    val skippedAlreadyDone: Int,
    val skippedBusy: Int,
)

enum class UgoiraExportFormat(val format: String) {
    MP4(DownloadEntryEntity.FORMAT_MP4),
    GIF(DownloadEntryEntity.FORMAT_GIF),
    ZIP(DownloadEntryEntity.FORMAT_ZIP);

    companion object {
        fun from(raw: String?): UgoiraExportFormat = entries.firstOrNull { it.format == raw } ?: MP4
    }
}
