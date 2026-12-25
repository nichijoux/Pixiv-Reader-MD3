package com.pixiv.reader.core.download

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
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

    override suspend fun start(spec: BatchDownloadSpec): BatchStartResult = withContext(Dispatchers.IO) {
        if (spec.targetUserId <= 0L || !spec.options.validSelection) return@withContext BatchStartResult.EmptySelection
        val ownerAccountId = sessionRepository.session.loggedInUid
        if (ownerAccountId <= 0L) return@withContext BatchStartResult.NotLoggedIn

        mutex.withLock {
            val lockKey = BatchDownloadEntity.activeLockKey(ownerAccountId, spec.targetUserId)
            batchDownloadDao.getActiveByLockKey(lockKey)?.let { existing ->
                return@withLock BatchStartResult.AlreadyActive(existing.id)
            }

            val now = System.currentTimeMillis()
            val entity = BatchDownloadEntity(
                ownerAccountId = ownerAccountId,
                targetUserId = spec.targetUserId,
                targetUserName = spec.targetUserName,
                targetUserAvatarUrl = spec.targetUserAvatarUrl,
                activeLockKey = lockKey,
                configJson = spec.toJson(),
                status = initialStatusFor(spec),
                scanPhase = UserWorksPaginator.initialPhase(spec),
                runGeneration = 1,
                continuationCount = 0,
                notifiedGeneration = -1,
                createdAt = now,
                updatedAt = now,
            )

            val batchId = batchDownloadDao.insertBatchIgnore(entity)
            if (batchId <= 0L) {
                val existing = batchDownloadDao.getActiveByLockKey(lockKey)
                return@withLock if (existing != null) {
                    BatchStartResult.AlreadyActive(existing.id)
                } else {
                    BatchStartResult.Failed("insert batch failed")
                }
            }

            try {
                withContext(NonCancellable) {
                    enqueueWork(
                        batchId = batchId,
                        expectedGeneration = 1,
                        unmeteredOnly = spec.unmeteredOnly,
                        policy = ExistingWorkPolicy.KEEP,
                        delayMs = 0L,
                    )
                }
                BatchStartResult.Started(batchId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "批量任务入队失败 batchId=$batchId", e)
                runCatching { batchDownloadDao.deleteBatch(batchId) }
                BatchStartResult.Failed(e.message.orEmpty())
            }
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

    private suspend fun resumeOrRetryInternal(batchId: Long): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val ownerAccountId = sessionRepository.session.loggedInUid
            if (ownerAccountId <= 0L) return@withLock false
            val before = batchDownloadDao.getBatch(batchId) ?: return@withLock false
            if (before.ownerAccountId != ownerAccountId) return@withLock false
            val spec = BatchDownloadSpec.fromJson(before.configJson) ?: return@withLock false

            val newGeneration = batchDownloadDao.prepareResumeOrRetry(
                batchId = batchId,
                ownerAccountId = ownerAccountId,
                initialStatus = initialStatusFor(spec),
            ) ?: return@withLock false

            try {
                withContext(NonCancellable) {
                    enqueueWork(
                        batchId = batchId,
                        expectedGeneration = newGeneration,
                        unmeteredOnly = spec.unmeteredOnly,
                        policy = ExistingWorkPolicy.REPLACE,
                        delayMs = 0L,
                    )
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "恢复/重试入队失败 batchId=$batchId，回滚批次状态", e)
                // 入队失败立即回滚，绝不留下占锁无任务的僵尸批次
                withContext(NonCancellable) {
                    batchDownloadDao.rollbackEnqueueFailure(
                        batchId = batchId,
                        expectedGeneration = newGeneration,
                        fallbackStatus = before.status,
                        fallbackLockKey = before.activeLockKey,
                        errorCode = before.lastErrorCode ?: BatchDownloadEntity.ERROR_NETWORK,
                    )
                }
                false
            }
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
            val activeBatches = batchDownloadDao.getActiveBatches()
            if (activeBatches.isEmpty()) return@withLock cancelled
            val currentUid = sessionRepository.session.loggedInUid
            val workManager = WorkManager.getInstance(context)
            val now = System.currentTimeMillis()

            activeBatches.forEach { snapshot ->
                val batch = batchDownloadDao.getBatch(snapshot.id) ?: return@forEach
                if (!batch.isActive || batch.status == BatchDownloadEntity.STATUS_PAUSED_AUTH) return@forEach

                if (currentUid <= 0L || currentUid != batch.ownerAccountId) {
                    if (batchDownloadDao.pauseBatchForAuthIfActive(batch.id, batch.runGeneration, now)) {
                        runCatching { workManager.cancelUniqueWork(workName(batch.id)).await() }
                        downloadEntryDao.pauseBatchEntries(batch.id)
                    }
                    return@forEach
                }

                val workInfo = batch.workId?.let { raw ->
                    runCatching { workManager.getWorkInfoById(UUID.fromString(raw)).get() }.getOrNull()
                }
                val stillAlive = workInfo != null && (
                    workInfo.state == WorkInfo.State.ENQUEUED ||
                        workInfo.state == WorkInfo.State.RUNNING ||
                        workInfo.state == WorkInfo.State.BLOCKED
                    )
                if (!stillAlive) {
                    val fresh = batchDownloadDao.getBatch(batch.id) ?: return@forEach
                    if (!fresh.isActive || fresh.runGeneration != batch.runGeneration) return@forEach
                    val spec = BatchDownloadSpec.fromJson(fresh.configJson) ?: return@forEach
                    batchDownloadDao.resetRunningItemsToPending(fresh.id, now)
                    val remainingDelay = ((fresh.nextRetryAt ?: 0L) - now).coerceAtLeast(0L)
                    runCatching {
                        enqueueWork(
                            batchId = fresh.id,
                            expectedGeneration = fresh.runGeneration,
                            unmeteredOnly = spec.unmeteredOnly,
                            policy = ExistingWorkPolicy.REPLACE,
                            delayMs = remainingDelay,
                        )
                    }.onFailure { e ->
                        Log.w(TAG, "启动对账续跑失败 batchId=${fresh.id}", e)
                    }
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

    private fun initialStatusFor(spec: BatchDownloadSpec): String {
        val networkReady = networkMonitor.isOnline.value &&
            (!spec.unmeteredOnly || networkMonitor.isUnmetered.value)
        return if (networkReady) {
            BatchDownloadEntity.STATUS_QUEUED
        } else {
            BatchDownloadEntity.STATUS_WAITING_NETWORK
        }
    }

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
