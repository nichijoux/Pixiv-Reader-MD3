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
import com.pixiv.reader.core.network.download.pendingImage
import com.pixiv.reader.core.common.download.imageTarget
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
        return submit(entry.forNewPage(pageIndex), ownerUid, pageIndex) == Submission.ENQUEUED
    }

    private suspend fun submit(entry: DownloadEntryEntity, ownerUid: Long, pageIndex: Int?): Submission {
        val request = DownloadQueue.buildIllustOrUgoiraWorkRequest(
            targetId = entry.targetId,
            isGif = entry.targetType == "ugoira",
            ugoiraFormat = UgoiraExportFormat.from(entry.format),
            workTag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey),
            scopeKey = entry.scopeKey,
            ownerUid = ownerUid,
            pageIndex = pageIndex,
        )
        return downloads.enqueueIfNeeded(entry, request) { previous ->
            isCompleteIllustArtifact(previous, entry.pageCount, pageIndex)
        }
    }

    suspend fun enqueueSelection(items: List<Illust>, selected: Set<Long>): UiMessage? {
        val targets = selectedWorks(items, selected, Illust::id)
        if (targets.isEmpty()) return null
        val result = submitSelection(targets.values)
        return if (result.enqueued > 0) UiMessage(
            CoreR.string.core_msg_batch_selected_enqueued, listOf(result.enqueued), MessageType.SUCCESS,
        ) else UiMessage(CoreR.string.core_msg_batch_selected_all_done)
    }

    suspend fun enqueue(illusts: List<Illust>): IllustBatchEnqueueResult =
        submitSelection(selectedWorks(illusts, null, Illust::id).values)

    private suspend fun submitSelection(illusts: Collection<Illust>): IllustBatchEnqueueResult {
        val ownerUid = session.loggedInUid
        return withContext(NonCancellable + Dispatchers.IO) {
            enqueueMutex.withLock {
                var enqueued = 0
                var skippedDone = 0

                for (illust in illusts) {
                    val isGif = illust.isGif()
                    val pending = pendingImage(
                        illust.id, illust, UgoiraExportFormat.MP4.takeIf { isGif },
                        pageCount = if (isGif) 1 else illust.page_count.coerceAtLeast(1),
                        directory = if (isGif) null else File(context.filesDir, "Downloads/pixiv_${illust.id}").path,
                    )
                    when (submit(pending, ownerUid, null)) {
                        Submission.ENQUEUED -> enqueued++
                        Submission.COMPLETE -> skippedDone++
                        Submission.BUSY -> Unit
                    }
                }

                IllustBatchEnqueueResult(enqueued, skippedDone)
            }
        }
    }
}

internal fun DownloadEntryEntity.forNewPage(index: Int?): DownloadEntryEntity {
    if (index == null) return this
    require(targetType == "illust")
    val page = imageTarget(targetId, null, index, pageCount)
    return copy(scopeKey = page.scope, payloadJson = DownloadQueue.withPageIndex(payloadJson, index))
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
        "ugoira" -> publishedFile(file.toPath())
        else -> false
    }
}
