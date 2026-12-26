package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.common.download.ImageActions
import com.pixiv.reader.core.common.download.pageNumber
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import kotlinx.coroutines.CoroutineScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload

interface IllustDownloadLauncher {
    suspend fun enqueue(entry: DownloadEntryEntity, ownerUid: Long, pageIndex: Int? = null): Boolean
}

fun IllustDownloadLauncher.imageActions(
    scope: CoroutineScope,
    session: SessionManager,
    notify: suspend (UiMessage) -> Unit,
    started: Int = CoreR.string.core_illust_download_started,
    exporting: Int = started,
): ImageActions<Illust?> {
    val owner = session.snapshot()
    return ImageActions(
        scope, current = { session.snapshot().generation == owner.generation },
        submit = { item, target, count ->
            val format = if (target.type == "ugoira") UgoiraExportFormat.from(target.format) else null
            val entry = pendingImage(target.id, item, format, count)
            enqueue(entry, owner.account?.user?.id ?: 0L, pageNumber(target.scope))
        },
        queued = { added, animated ->
            notify(UiMessage(when {
                !added -> CoreR.string.core_msg_batch_selected_all_done
                animated -> exporting
                else -> started
            }))
        },
        failed = { notify(UiMessage(CoreR.string.core_msg_action_failed, listOf(it.message.orEmpty()))) },
    )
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
