package com.pixiv.reader.core.network.download

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.illust.IllustDownloadWorker

/**
 * 下载队列助手：入队建 pending 条目，Worker 按网络约束在联网时起跑并覆写状态；
 * 统一检查在途批次归属，禁止独立入队或重试覆写批次正在执行的条目。
 */
object DownloadQueue {

    private const val TAG_PREFIX = "pixiv_download"
    private const val OWNER_PREFIX = "pixiv_owner:"

    fun ownerTag(uid: Long) = "$OWNER_PREFIX$uid"

    internal fun owner(tags: Set<String>) = tags.firstOrNull { it.startsWith(OWNER_PREFIX) }
        ?.removePrefix(OWNER_PREFIX)?.toLongOrNull()

    fun networkConstraints(): Constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun workTag(targetType: String, targetId: Long, format: String, scopeKey: String): String =
        "$TAG_PREFIX:$targetType:$targetId:$format:$scopeKey"

    fun buildIllustOrUgoiraWorkRequest(
        targetId: Long,
        isGif: Boolean,
        ugoiraFormat: UgoiraExportFormat = UgoiraExportFormat.MP4,
        workTag: String,
        ownerUid: Long,
    ): OneTimeWorkRequest = (if (isGif) {
        OneTimeWorkRequestBuilder<UgoiraExportWorker>().setInputData(
            workDataOf(
                UgoiraExportWorker.KEY_ILLUST_ID to targetId,
                UgoiraExportWorker.KEY_FORMAT to ugoiraFormat.format,
            ),
        )
    } else {
        OneTimeWorkRequestBuilder<IllustDownloadWorker>()
            .setInputData(workDataOf(IllustDownloadWorker.KEY_ILLUST_ID to targetId))
    })
        .setConstraints(networkConstraints())
        .addTag(workTag)
        .addTag(ownerTag(ownerUid))
        .build()

    /** 先按需落库 pending 再唯一入队；入队失败且条目仍为本次写入时回滚至 [previous]。 */
    suspend fun enqueueWithRollback(
        workManager: WorkManager,
        dao: DownloadEntryDao,
        workTag: String,
        request: OneTimeWorkRequest,
        pending: DownloadEntryEntity,
        previous: DownloadEntryEntity?,
        writePending: Boolean = true,
    ) {
        if (writePending) dao.upsert(pending)
        try {
            workManager.enqueueUniqueWork(workTag, ExistingWorkPolicy.KEEP, request).await()
        } catch (e: Exception) {
            if (writePending && dao.get(pending.targetType, pending.targetId, pending.format, pending.scopeKey) == pending) {
                if (previous == null) dao.delete(pending) else dao.upsert(previous)
            }
            throw e
        }
    }

    /**
     * 若目标已被活跃批次认领，拒绝覆写并返回 false；否则写入 pending（清 activeBatchId）返回 true。
     */
    suspend fun markPending(dao: DownloadEntryDao, entry: DownloadEntryEntity): Boolean {
        val existing = dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        if (existing?.activeBatchId != null) return false
        dao.upsert(
            entry.copy(
                status = DownloadEntryEntity.STATUS_PENDING,
                localPath = if (entry.targetType == "novel") existing?.localPath else entry.localPath,
                activeBatchId = null,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        return true
    }

    /** 与 [DownloadClaimRegistry] 共用原子边界，确保入队期间不会与批次或并发 Worker 撞车。 */
    suspend fun markPendingIfFree(
        dao: DownloadEntryDao,
        claimRegistry: DownloadClaimRegistry,
        entry: DownloadEntryEntity,
    ): Boolean {
        val key = ArtifactKey.fromEntry(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        val outcome = claimRegistry.withClaim(key) {
            val existing = dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
            if (existing?.activeBatchId != null) return@withClaim false
            val alreadyActive = existing?.status == DownloadEntryEntity.STATUS_PENDING ||
                existing?.status == DownloadEntryEntity.STATUS_DOWNLOADING
            if (!alreadyActive) {
                dao.upsert(
                    entry.copy(
                        status = DownloadEntryEntity.STATUS_PENDING,
                        localPath = if (entry.targetType == "novel") existing?.localPath else entry.localPath,
                        activeBatchId = null,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            true
        }
        return outcome is ClaimOutcome.Acquired && outcome.value
    }
}
