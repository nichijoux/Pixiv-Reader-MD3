package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.network.download.IllustBatchEnqueueResult
import com.pixiv.reader.core.network.download.IllustDownloadLauncher
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.download.UgoiraExportWorker

import android.content.Context
import com.pixiv.api.model.Illust
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.common.download.pageScope
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.illust.IllustDownloadWorker
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 多选插画批量入队器（收藏夹 / 搜索结果共用）：
 * 统一经 [DownloadClaimRegistry] + 批次归属守卫防并发冲突，
 * 静态插画/漫画走 [IllustDownloadWorker]，动图走 [UgoiraExportWorker]（默认 MP4）。
 */
@Singleton
class IllustDownloadEnqueuer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloads: DownloadCoordinator,
    private val session: SessionManager,
) : IllustDownloadLauncher {
    private val enqueueMutex = Mutex()

    override suspend fun enqueue(entry: DownloadEntryEntity, ownerUid: Long, pageIndex: Int?): Boolean {
        val pending = entry.forNewPage(pageIndex)
        val request = DownloadQueue.buildIllustOrUgoiraWorkRequest(
            targetId = entry.targetId,
            isGif = entry.targetType == "ugoira",
            ugoiraFormat = UgoiraExportFormat.from(entry.format),
            workTag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, pending.scopeKey),
            scopeKey = pending.scopeKey,
            ownerUid = ownerUid,
            pageIndex = pageIndex,
        )
        return downloads.enqueueIfNeeded(pending, request) { previous ->
            isCompleteIllustArtifact(previous, pending.pageCount, pageIndex)
        } == Submission.ENQUEUED
    }

    suspend fun enqueueSelection(items: List<Illust>, selected: Set<Long>): UiMessage? {
        val targets = items.filter { it.id in selected }
        if (targets.isEmpty()) return null
        val result = enqueue(targets)
        return if (result.enqueued > 0) UiMessage(
            CoreR.string.core_msg_batch_selected_enqueued, listOf(result.enqueued), MessageType.SUCCESS,
        ) else UiMessage(CoreR.string.core_msg_batch_selected_all_done)
    }

    suspend fun enqueue(illusts: List<Illust>): IllustBatchEnqueueResult = withContext(NonCancellable + Dispatchers.IO) {
        val ownerUid = session.loggedInUid
        enqueueMutex.withLock {
            val unique = illusts.distinctBy { it.id }.filter { it.id > 0L }
            var enqueued = 0
            var skippedDone = 0

            for (illust in unique) {
                val isGif = illust.isGif()
                val targetType = if (isGif) "ugoira" else IllustDownloadWorker.TARGET_TYPE
                val format = if (isGif) UgoiraExportFormat.MP4.format else ""
                val workTag = DownloadQueue.workTag(targetType, illust.id, format, "")
                val localPath = if (isGif) {
                    null
                } else {
                    File(context.filesDir, "Downloads/pixiv_${illust.id}").path
                }
                val pending = DownloadEntryEntity(
                    targetId = illust.id,
                    targetType = targetType,
                    title = illust.title.orEmpty(),
                    coverUrl = illust.bestCoverUrl,
                    format = format,
                    localPath = localPath,
                    status = DownloadEntryEntity.STATUS_PENDING,
                    progress = 0,
                    pageCount = if (isGif) 1 else illust.page_count.coerceAtLeast(1),
                    width = illust.width,
                    height = illust.height,
                    payloadJson = illust.snapshotPayload(),
                    activeBatchId = null,
                    authorId = illust.user?.id?.takeIf { it > 0L },
                    authorName = illust.user?.name,
                )
                val request = DownloadQueue.buildIllustOrUgoiraWorkRequest(
                    ownerUid = ownerUid,
                    targetId = illust.id,
                    isGif = isGif,
                    ugoiraFormat = UgoiraExportFormat.MP4,
                    workTag = workTag,
                )
                val outcome = downloads.enqueueIfNeeded(pending, request) { previous ->
                    isCompleteIllustArtifact(previous, illust.page_count)
                }
                when (outcome) {
                    Submission.ENQUEUED -> enqueued++
                    Submission.COMPLETE -> skippedDone++
                    Submission.BUSY -> Unit
                }
            }

            IllustBatchEnqueueResult(enqueued, skippedDone)
        }
    }
}

internal fun DownloadEntryEntity.forNewPage(index: Int?): DownloadEntryEntity {
    if (index == null) return this
    require(targetType == "illust" && (pageCount <= 0 || index < pageCount))
    return copy(scopeKey = pageScope(index), payloadJson = DownloadQueue.withPageIndex(payloadJson, index))
}

internal fun isCompleteIllustArtifact(
    entry: DownloadEntryEntity?,
    expectedPageCount: Int,
    page: Int? = null,
): Boolean {
    if (entry?.status != DownloadEntryEntity.STATUS_DONE) return false
    val path = entry.localPath?.takeIf { it.isNotBlank() } ?: return false
    val file = File(path)
    return when (entry.targetType) {
        "illust" -> if (page == null) {
            DownloadIntegrityChecker.checkIllustDir(file, maxOf(expectedPageCount, entry.pageCount)) == IntegrityResult.COMPLETE
        } else {
            entry.scopeKey == pageScope(page) && DownloadIntegrityChecker.completePage(file, page)
        }
        "ugoira" -> file.isFile && file.length() > 0L
        else -> false
    }
}
