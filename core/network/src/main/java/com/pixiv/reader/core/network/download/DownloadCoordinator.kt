package com.pixiv.reader.core.network.download

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.await
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal enum class Submission { ENQUEUED, COMPLETE, BUSY }

class DownloadCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: DownloadEntryDao,
    private val claims: DownloadClaimRegistry,
) {
    suspend fun enqueue(entry: DownloadEntryEntity, request: OneTimeWorkRequest): Boolean =
        enqueueIfNeeded(entry, request) { false } == Submission.ENQUEUED

    internal suspend fun enqueueIfNeeded(
        entry: DownloadEntryEntity,
        request: OneTimeWorkRequest,
        complete: (DownloadEntryEntity?) -> Boolean,
    ): Submission =
        withContext(Dispatchers.IO + NonCancellable) {
            val manager = WorkManager.getInstance(context)
            val tag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
            require(tag in request.tags)
            submitDownload(
                entry, claims, complete,
                read = { dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey) },
                write = { if (it == null) dao.delete(entry) else dao.upsert(it) },
                scheduled = { manager.getWorkInfosForUniqueWork(tag).get().any { !it.state.isFinished } },
                schedule = { manager.enqueueUniqueWork(tag, ExistingWorkPolicy.KEEP, request).await() },
            )
        }
}

internal suspend fun submitDownload(
    entry: DownloadEntryEntity,
    claims: DownloadClaimRegistry,
    complete: (DownloadEntryEntity?) -> Boolean,
    read: suspend () -> DownloadEntryEntity?,
    write: suspend (DownloadEntryEntity?) -> Unit,
    scheduled: suspend () -> Boolean,
    schedule: suspend () -> Unit,
): Submission {
    val key = ArtifactKey.fromEntry(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
    val outcome = claims.withClaim(key) {
        val previous = read()
        if (complete(previous)) return@withClaim Submission.COMPLETE
        // 失败条目可能仍在 WorkManager 退避中，不能仅凭 Room 状态判断任务是否结束。
        if (previous?.activeBatchId != null || scheduled()) return@withClaim Submission.BUSY
        val pending = entry.copy(
            status = DownloadEntryEntity.STATUS_PENDING,
            localPath = if (entry.targetType == "novel") previous?.localPath else entry.localPath,
            activeBatchId = null,
            updatedAt = System.currentTimeMillis(),
        )
        write(pending)
        try {
            schedule()
        } catch (e: Exception) {
            if (read() == pending) write(previous)
            throw e
        }
        Submission.ENQUEUED
    }
    return (outcome as? ClaimOutcome.Acquired)?.value ?: Submission.BUSY
}
