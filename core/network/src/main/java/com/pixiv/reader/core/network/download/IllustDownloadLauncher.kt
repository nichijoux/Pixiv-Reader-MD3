package com.pixiv.reader.core.network.download

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload

interface IllustDownloadLauncher {
    suspend fun enqueue(entry: DownloadEntryEntity, ownerUid: Long, pageIndex: Int? = null): Boolean
}

// 详情、查看器与多选都在点击时冻结卡片。无详情时仅保留 ID，由 Worker 补取原图。
fun pendingImage(
    id: Long,
    illust: Illust?,
    animation: UgoiraExportFormat?,
    pageCount: Int = illust?.page_count ?: 0,
    directory: String? = null,
): DownloadEntryEntity {
    require(id > 0 && (illust == null || illust.id == id))
    return DownloadEntryEntity(
        targetId = id,
        targetType = if (animation == null) "illust" else "ugoira",
        format = animation?.format.orEmpty(),
        title = illust?.title,
        coverUrl = illust?.bestCoverUrl,
        localPath = directory,
        pageCount = pageCount,
        width = illust?.width ?: 0,
        height = illust?.height ?: 0,
        payloadJson = illust?.snapshotPayload(),
        authorId = illust?.user?.id?.takeIf { it > 0L },
        authorName = illust?.user?.name,
    )
}

data class IllustBatchEnqueueResult(
    val enqueued: Int,
    val skippedAlreadyDone: Int,
)
