package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.model.BatchStage
import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.app.download.UserBatchDownloadWorker
import com.pixiv.reader.core.network.monitor.NetworkMonitor
import com.pixiv.reader.core.network.session.SessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 批量下载调度器：所有批次生命周期提交（启动/续跑/取消/重试/恢复/对账/登出中止）共用同一 [mutex] 与执行代次校验，
 * 先持久化状态意图再操作 WorkManager，杜绝旧快照回写、占锁僵尸批次与跨账号串扰。
 */
@Singleton
class BatchDownloadLauncherImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val batchDownloadDao: BatchDownloadDao,
    private val downloadEntryDao: DownloadEntryDao,
    private val storage: DownloadStorage,
    private val sessionRepository: SessionRepository,
    private val networkMonitor: NetworkMonitor,
) : BatchDownloadLauncher {

    private val mutex = Mutex()

    private val scheduler = BatchScheduler(
        account = { sessionRepository.session.loggedInUid },
        owner = BatchDownloadEntity::ownerAccountId,
        progress = BatchDownloadEntity::progress,
        activeId = { owner, author ->
            batchDownloadDao.getActiveByLockKey(BatchDownloadEntity.activeLockKey(owner, author))?.id
        },
        read = batchDownloadDao::getBatch,
        schedule = { row, replace ->
            enqueueWork(
                row.id, row.runGeneration, row.progress().unmeteredOnly,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                ((row.nextRetryAt ?: 0L) - System.currentTimeMillis()).coerceAtLeast(0L),
            )
        },
    )

    override suspend fun start(spec: BatchDownloadSpec) = withContext(Dispatchers.IO) {
        mutex.withLock {
            scheduler.start(
                spec, initialStatusFor(spec),
                create = { owner, state ->
                    val row = BatchDownloadEntity(
                        ownerAccountId = owner, targetUserId = state.targetUserId,
                        targetUserName = state.targetUserName, targetUserAvatarUrl = state.targetUserAvatarUrl,
                        activeLockKey = BatchDownloadEntity.activeLockKey(owner, state.targetUserId),
                        configJson = spec.toJson(), status = state.status.name.lowercase(),
                        scanPhase = spec.options.firstPhase(),
                    )
                    batchDownloadDao.insertBatchIgnore(row).takeIf { it > 0L }?.let { row.copy(id = it) }
                },
                rollback = { row, error ->
                    Log.w(TAG, "批量任务入队失败 batchId=${row.id}", error)
                    runCatching { batchDownloadDao.deleteBatch(row.id) }
                },
            )
        }
    }

    /**
     * 供分段续跑与长冷却退避调用：在 [mutex] 内校验执行代次仍匹配且未超跨段续跑上限后，
     * 更新状态为 WAITING_RETRY 并提交延迟续跑任务，防与取消/登出竞态复活。
     */
    suspend fun scheduleContinuationIfGeneration(
        batchId: Long,
        expectedGeneration: Int,
        unmeteredOnly: Boolean,
        delayMs: Long,
        errorCode: String?,
    ): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        mutex.withLock {
            val latest = batchDownloadDao.getBatch(batchId) ?: return@withLock false
            if (latest.runGeneration != expectedGeneration || !latest.isActive) return@withLock false

            val nextContinuations = latest.continuationCount + 1
            val now = System.currentTimeMillis()
            if (nextContinuations > MAX_CONTINUATIONS) {
                batchDownloadDao.markBatchTerminalIfGeneration(
                    batchId = batchId,
                    expectedGeneration = expectedGeneration,
                    terminalStatus = BatchDownloadEntity.STATUS_FAILED,
                    errorCode = errorCode ?: BatchDownloadEntity.ERROR_NETWORK,
                    now = now,
                )
                return@withLock false
            }

            val safeDelay = delayMs.coerceAtLeast(0L)
            batchDownloadDao.updateBatch(
                latest.copy(
                    status = BatchDownloadEntity.STATUS_WAITING_RETRY,
                    continuationCount = nextContinuations,
                    lastErrorCode = errorCode,
                    nextRetryAt = now + safeDelay,
                    currentItemTitle = null,
                    updatedAt = now,
                ),
            )
            try {
                enqueueWork(
                    batchId = batchId,
                    expectedGeneration = expectedGeneration,
                    unmeteredOnly = unmeteredOnly,
                    policy = ExistingWorkPolicy.REPLACE,
                    delayMs = safeDelay,
                )
                true
            } catch (e: Exception) {
                Log.w(TAG, "续跑入队失败 batchId=$batchId", e)
                batchDownloadDao.markBatchTerminalIfGeneration(
                    batchId = batchId,
                    expectedGeneration = expectedGeneration,
                    terminalStatus = BatchDownloadEntity.STATUS_FAILED,
                    errorCode = errorCode ?: BatchDownloadEntity.ERROR_NETWORK,
                )
                false
            }
        }
    }

    override suspend fun cancel(batchId: Long, requireCurrentAccount: Boolean) =
        withContext(NonCancellable + Dispatchers.IO) {
            val cancelled = mutex.withLock {
                val requiredUid = if (requireCurrentAccount) {
                    sessionRepository.session.loggedInUid.takeIf { it > 0L } ?: return@withLock false
                } else {
                    null
                }
                // 先在 DB 原子落盘取消意图并推进代次（仅对活跃态生效，避免过期通知覆写已完成批次）
                val changed = batchDownloadDao.markBatchCancelledIfActive(
                    batchId = batchId,
                    requiredOwnerAccountId = requiredUid,
                )
                if (changed) stopBatchWork(WorkManager.getInstance(context), batchId)
                changed
            }
            if (cancelled) storage.cleanCancelledBatch(batchId)
        }

    override suspend fun retryFailed(batchId: Long): Boolean = resumeOrRetryInternal(batchId)

    override suspend fun resumePaused(batchId: Long): Boolean = resumeOrRetryInternal(batchId)

    private suspend fun resumeOrRetryInternal(batchId: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            scheduler.retry(
                batchId, allowAuth = true,
                prepare = { row, _ ->
                    val spec = BatchDownloadSpec.fromJson(row.configJson)
                    if (spec == null) null else batchDownloadDao.prepareResumeOrRetry(
                        batchId, row.ownerAccountId, initialStatusFor(spec).name.lowercase(),
                    )?.let { row.copy(runGeneration = it, nextRetryAt = null) }
                },
                rollback = { before, submitted, error ->
                    Log.w(TAG, "批次重试入队失败 batchId=$batchId", error)
                    batchDownloadDao.rollbackEnqueueFailure(
                        batchId, submitted.runGeneration, before.status, before.activeLockKey,
                        before.lastErrorCode ?: BatchDownloadEntity.ERROR_NETWORK,
                    )
                },
            )
        }
    }

    override suspend fun dismiss(batchId: Long) = withContext(Dispatchers.IO) {
        val ownerAccountId = sessionRepository.session.loggedInUid
        if (ownerAccountId <= 0L) return@withContext
        batchDownloadDao.dismissBatchForAccount(batchId, ownerAccountId)
    }

    /**
     * 冷启动对账：在 [mutex] 内逐批检查账号归属与 WorkManager 实时状态，
     * 全程使用条件更新防止覆盖期间已经落终态的批次。
     */
    override suspend fun reconcileOnStartup() = withContext(Dispatchers.IO) {
        val cancelled = mutex.withLock {
            val (cancelled, orphaned) = downloadEntryDao.orphanBatchIds().partition {
                batchDownloadDao.getBatch(it)?.status == BatchDownloadEntity.STATUS_CANCELLED
            }
            if (orphaned.isNotEmpty()) downloadEntryDao.discardOrphanWork(orphaned)
            val workManager = WorkManager.getInstance(context)
            val now = System.currentTimeMillis()
            for (snapshot in batchDownloadDao.getActiveBatches()) {
                try {
                    scheduler.restore(
                        snapshot.id,
                        running = { row ->
                            row.workId?.let { id ->
                                runCatching { workManager.getWorkInfoById(UUID.fromString(id)).get() }.getOrNull()
                            }?.state?.isFinished == false
                        },
                        pause = { row ->
                            if (batchDownloadDao.pauseBatchForAuthIfActive(row.id, row.runGeneration, now)) {
                                runCatching { workManager.cancelUniqueWork(workName(row.id)).await() }
                                downloadEntryDao.pauseBatchEntries(row.id)
                            }
                        },
                        prepare = { before, row ->
                            val valid = row.runGeneration == before.runGeneration && BatchDownloadSpec.fromJson(row.configJson) != null
                            if (valid) batchDownloadDao.resetRunningItemsToPending(row.id, now)
                            valid
                        },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.w(TAG, "启动对账续跑失败 batchId=${snapshot.id}", failure)
                }
            }
            cancelled
        }
        for (id in cancelled) storage.cleanCancelledBatch(id)
    }

    /** 仅中止失效账号 [accountId] 下的活跃批次，绝不误伤切换后新账号刚创建的任务。 */
    override suspend fun onSessionInvalidated(accountId: Long, explicitLogout: Boolean) =
        withContext(NonCancellable + Dispatchers.IO) {
            if (accountId <= 0L) return@withContext
            val cancelled = mutableListOf<Long>()
            mutex.withLock {
                val activeBatches = batchDownloadDao.getActiveBatchesForAccount(accountId)
                val workManager = WorkManager.getInstance(context)
                val now = System.currentTimeMillis()
                activeBatches.forEach { batch ->
                    val transitioned = if (explicitLogout) {
                        batchDownloadDao.markBatchCancelledIfActive(batch.id, accountId, now)
                    } else {
                        batchDownloadDao.pauseBatchForAuthIfActive(batch.id, batch.runGeneration, now)
                    }
                    if (!transitioned) return@forEach
                    stopBatchWork(workManager, batch.id)
                    if (explicitLogout) cancelled += batch.id else downloadEntryDao.pauseBatchEntries(batch.id)
                }
            }
            for (id in cancelled) storage.cleanCancelledBatch(id)
        }

    private suspend fun stopBatchWork(workManager: WorkManager, batchId: Long) {
        runCatching { workManager.cancelUniqueWork(workName(batchId)).await() }
        runCatching { workManager.cancelAllWorkByTag(batchTag(batchId)).await() }
    }

    private fun initialStatusFor(spec: BatchDownloadSpec): BatchStage =
        spec.options.initialStage(networkMonitor.isOnline.value) { networkMonitor.isUnmetered.value }

    private suspend fun enqueueWork(
        batchId: Long,
        expectedGeneration: Int,
        unmeteredOnly: Boolean,
        policy: ExistingWorkPolicy,
        delayMs: Long,
    ): OneTimeWorkRequest {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (unmeteredOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<UserBatchDownloadWorker>()
            .setInputData(
                workDataOf(
                    UserBatchDownloadWorker.KEY_BATCH_ID to batchId,
                    UserBatchDownloadWorker.KEY_GENERATION to expectedGeneration,
                ),
            )
            .setConstraints(constraints)
            .apply {
                if (delayMs > 0L) setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            }
            .addTag(TAG_ALL_BATCH)
            .addTag(batchTag(batchId))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(batchId), policy, request)
            .await()
        batchDownloadDao.updateWorkIdIfGeneration(batchId, expectedGeneration, request.id.toString())
        return request
    }

    companion object {
        private const val TAG = "BatchDownloadLauncher"
        const val TAG_ALL_BATCH = "pixiv_batch_download"
        private const val MAX_CONTINUATIONS = 20

        fun workName(batchId: Long): String = "pixiv_batch_work_$batchId"

        fun batchTag(batchId: Long): String = "pixiv_batch:$batchId"
    }
}
