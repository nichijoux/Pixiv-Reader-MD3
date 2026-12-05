package com.pixiv.reader.core.network.download

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.database.dao.DownloadEntryDao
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

data class IllustBatchEnqueueResult(
    val enqueued: Int,
    val skippedAlreadyDone: Int,
    val skippedBusy: Int,
)

/**
 * 多选插画批量入队器（收藏夹 / 搜索结果共用）：
 * 统一经 [DownloadClaimRegistry] + 批次归属守卫防并发冲突，
 * 静态插画/漫画走 [IllustDownloadWorker]，动图走 [UgoiraExportWorker]（默认 MP4）。
 */
@Singleton
class IllustDownloadEnqueuer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloadEntryDao: DownloadEntryDao,
    private val downloadClaimRegistry: DownloadClaimRegistry,
) {
    private val enqueueMutex = Mutex()

    suspend fun enqueue(illusts: List<Illust>): IllustBatchEnqueueResult = withContext(NonCancellable + Dispatchers.IO) {
        enqueueMutex.withLock {
            val unique = illusts.distinctBy { it.id }.filter { it.id > 0L }
            if (unique.isEmpty()) return@withLock IllustBatchEnqueueResult(0, 0, 0)

            val workManager = WorkManager.getInstance(context)
            var enqueued = 0
            var skippedDone = 0
            var skippedBusy = 0

            for (illust in unique) {
                val isGif = illust.isGif()
                val targetType = if (isGif) "ugoira" else IllustDownloadWorker.TARGET_TYPE
                val format = if (isGif) UgoiraExportFormat.MP4.format else ""
                val workTag = DownloadQueue.workTag(targetType, illust.id, format, "")
                val artifactKey = ArtifactKey.fromEntry(targetType, illust.id, format)

                val outcome = downloadClaimRegistry.withClaim(artifactKey) {
                    val previous = downloadEntryDao.get(targetType, illust.id, format)
                    if (isCompleteIllustArtifact(previous, illust.page_count)) {
                        return@withClaim ItemEnqueueOutcome.ALREADY_DONE
                    }
                    if (previous?.activeBatchId != null ||
                        previous?.status == DownloadEntryEntity.STATUS_PENDING ||
                        previous?.status == DownloadEntryEntity.STATUS_DOWNLOADING
                    ) {
                        return@withClaim ItemEnqueueOutcome.BUSY
                    }
                    val localPath = if (isGif) {
                        File(context.filesDir, "Downloads/ugoira_${illust.id}").path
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
                    val request = (if (isGif) {
                        OneTimeWorkRequestBuilder<UgoiraExportWorker>()
                            .setInputData(
                                workDataOf(
                                    UgoiraExportWorker.KEY_ILLUST_ID to illust.id,
                                    UgoiraExportWorker.KEY_FORMAT to UgoiraExportFormat.MP4.format,
                                ),
                            )
                    } else {
                        OneTimeWorkRequestBuilder<IllustDownloadWorker>()
                            .setInputData(workDataOf(IllustDownloadWorker.KEY_ILLUST_ID to illust.id))
                    })
                        .setConstraints(DownloadQueue.networkConstraints())
                        .addTag(workTag)
                        .build()

                    downloadEntryDao.upsert(pending)
                    try {
                        workManager.enqueueUniqueWork(workTag, ExistingWorkPolicy.KEEP, request).await()
                    } catch (e: Exception) {
                        if (downloadEntryDao.get(targetType, illust.id, format) == pending) {
                            if (previous == null) downloadEntryDao.delete(pending)
                            else downloadEntryDao.upsert(previous)
                        }
                        throw e
                    }
                    ItemEnqueueOutcome.ENQUEUED
                }

                when (outcome) {
                    is ClaimOutcome.Busy -> skippedBusy++
                    is ClaimOutcome.Acquired -> when (outcome.value) {
                        ItemEnqueueOutcome.ENQUEUED -> enqueued++
                        ItemEnqueueOutcome.ALREADY_DONE -> skippedDone++
                        ItemEnqueueOutcome.BUSY -> skippedBusy++
                    }
                }
            }

            IllustBatchEnqueueResult(
                enqueued = enqueued,
                skippedAlreadyDone = skippedDone,
                skippedBusy = skippedBusy,
            )
        }
    }

    private enum class ItemEnqueueOutcome { ENQUEUED, ALREADY_DONE, BUSY }
}

internal fun isCompleteIllustArtifact(entry: DownloadEntryEntity?, expectedPageCount: Int): Boolean {
    if (entry?.status != DownloadEntryEntity.STATUS_DONE) return false
    val path = entry.localPath?.takeIf { it.isNotBlank() } ?: return false
    val file = File(path)
    return when (entry.targetType) {
        "illust" -> DownloadIntegrityChecker.checkIllustDir(
            file, maxOf(expectedPageCount, entry.pageCount),
        ) == IntegrityResult.COMPLETE
        "ugoira" -> file.isFile && file.length() > 0L
        else -> false
    }
}
