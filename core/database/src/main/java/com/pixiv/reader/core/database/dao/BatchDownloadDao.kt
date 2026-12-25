package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.pixiv.reader.core.common.model.BatchCounts
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.canResume
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BatchDownloadDao {

    @Query(
        "SELECT * FROM batch_download WHERE ownerAccountId = :ownerAccountId AND dismissed = 0 " +
            "ORDER BY CASE WHEN activeLockKey IS NOT NULL THEN 0 ELSE 1 END ASC, updatedAt DESC",
    )
    fun observeVisibleBatchesForAccount(ownerAccountId: Long): Flow<List<BatchDownloadEntity>>

    // 未投递的老批次不能因排序截断而漏报，另取最近十条供冷启动清理遗留通知。
    @Query(
        "SELECT * FROM batch_download WHERE activeLockKey IS NOT NULL " +
            "OR (notifiedGeneration < runGeneration AND status IN ('done', 'partial_failed', 'failed', 'paused_auth')) " +
            "OR id IN (SELECT id FROM batch_download WHERE activeLockKey IS NULL OR status = 'paused_auth' " +
            "ORDER BY updatedAt DESC, id DESC LIMIT 10) ORDER BY updatedAt DESC, id DESC",
    )
    fun observeNotificationBatches(): Flow<List<BatchDownloadEntity>>

    @Query("SELECT * FROM batch_download WHERE activeLockKey = :lockKey LIMIT 1")
    fun observeActiveByLockKey(lockKey: String): Flow<BatchDownloadEntity?>

    @Query("SELECT * FROM batch_download WHERE id = :id LIMIT 1")
    suspend fun getBatch(id: Long): BatchDownloadEntity?

    @Query("SELECT * FROM batch_download WHERE activeLockKey IS NOT NULL ORDER BY createdAt ASC")
    suspend fun getActiveBatches(): List<BatchDownloadEntity>

    @Query(
        "SELECT * FROM batch_download WHERE ownerAccountId = :ownerAccountId AND activeLockKey IS NOT NULL ORDER BY createdAt ASC",
    )
    suspend fun getActiveBatchesForAccount(ownerAccountId: Long): List<BatchDownloadEntity>

    @Query("SELECT * FROM batch_download WHERE activeLockKey = :lockKey LIMIT 1")
    suspend fun getActiveByLockKey(lockKey: String): BatchDownloadEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBatchIgnore(entity: BatchDownloadEntity): Long

    @Update
    suspend fun updateBatch(entity: BatchDownloadEntity)

    @Query(
        "UPDATE batch_download SET workId = :workId, updatedAt = :updatedAt " +
            "WHERE id = :batchId AND runGeneration = :expectedGeneration",
    )
    suspend fun updateWorkIdIfGeneration(
        batchId: Long,
        expectedGeneration: Int,
        workId: String?,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int

    /** 仅当批次代次匹配且尚未对该代次发过通知时标记，重试开启新代次后可再次正常通知。 */
    @Query(
        "UPDATE batch_download SET notifiedGeneration = :generation " +
            "WHERE id = :batchId AND runGeneration = :generation AND notifiedGeneration < :generation",
    )
    suspend fun markGenerationNotified(batchId: Long, generation: Int): Int

    @Query(
        "UPDATE batch_download SET dismissed = 1, updatedAt = :updatedAt " +
            "WHERE id = :batchId AND ownerAccountId = :ownerAccountId",
    )
    suspend fun dismissBatchForAccount(
        batchId: Long,
        ownerAccountId: Long,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM batch_download WHERE id = :batchId")
    suspend fun deleteBatch(batchId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemsIgnore(items: List<BatchDownloadItemEntity>): List<Long>

    @Query("SELECT artifactKey FROM batch_download_item WHERE batchId = :batchId")
    suspend fun artifactKeys(batchId: Long): List<String>

    @Query(
        "SELECT * FROM batch_download_item WHERE batchId = :batchId AND status = 'pending' ORDER BY orderIndex ASC LIMIT 1",
    )
    suspend fun getNextPendingItem(batchId: Long): BatchDownloadItemEntity?

    @Query("SELECT COUNT(*) FROM batch_download_item WHERE batchId = :batchId")
    suspend fun countItems(batchId: Long): Int

    @Query("SELECT COUNT(*) FROM batch_download_item WHERE batchId = :batchId AND status = :status")
    suspend fun countItemsByStatus(batchId: Long, status: String): Int

    @Query("SELECT MAX(orderIndex) FROM batch_download_item WHERE batchId = :batchId")
    suspend fun maxOrderIndex(batchId: Long): Int?

    @Query(
        "UPDATE batch_download_item SET status = :status, attemptCount = :attemptCount, " +
            "lastError = :lastError, updatedAt = :now WHERE id = :itemId AND batchId = :batchId " +
            "AND (status = 'pending' OR (status = 'running' AND :status != 'running'))",
    )
    suspend fun updateUnfinishedItem(
        batchId: Long,
        itemId: Long,
        status: String,
        attemptCount: Int,
        lastError: String?,
        now: Long,
    ): Int

    @Query(
        "UPDATE batch_download_item SET status = 'pending', updatedAt = :updatedAt " +
            "WHERE batchId = :batchId AND status = 'running'",
    )
    suspend fun resetRunningItemsToPending(
        batchId: Long,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int

    @Query(
        "UPDATE batch_download_item SET status = 'cancelled', updatedAt = :updatedAt " +
            "WHERE batchId = :batchId AND status IN ('pending', 'running')",
    )
    suspend fun markUnfinishedItemsCancelled(
        batchId: Long,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int

    @Query(
        "UPDATE batch_download_item SET status = 'pending', attemptCount = 0, lastError = NULL, updatedAt = :updatedAt " +
            "WHERE batchId = :batchId AND status = 'failed'",
    )
    suspend fun resetFailedItemsToPending(
        batchId: Long,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int

    @Transaction
    suspend fun startPhaseIfGeneration(batchId: Long, generation: Int, status: String): Boolean {
        val batch = getBatch(batchId) ?: return false
        if (batch.runGeneration != generation || batch.isTerminal) return false
        val now = System.currentTimeMillis()
        resetRunningItemsToPending(batchId, now)
        val resumed = batch.copy(status = status, lastErrorCode = null, nextRetryAt = null)
        updateBatch(resumed.withRecountedStats(batchId, now))
        return true
    }

    @Transaction
    suspend fun startItemIfGeneration(batchId: Long, generation: Int, item: BatchDownloadItemEntity): Boolean {
        val batch = getBatch(batchId) ?: return false
        if (batch.runGeneration != generation || batch.isTerminal) return false
        val now = System.currentTimeMillis()
        if (item.batchId != batchId) return false
        val changed = updateUnfinishedItem(
            batchId, item.id, BatchDownloadItemEntity.STATUS_RUNNING, item.attemptCount, item.lastError, now,
        )
        if (changed == 0) return false
        updateBatch(batch.copy(currentItemTitle = item.title, updatedAt = now))
        return true
    }

    @Transaction
    suspend fun appendScannedPageIfGeneration(
        batchId: Long,
        expectedGeneration: Int,
        items: List<BatchDownloadItemEntity>,
        nextScanPhase: String,
        nextScanUrl: String?,
        nextCollectedInPhase: Int,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val batch = getBatch(batchId) ?: return false
        if (batch.runGeneration != expectedGeneration || batch.isTerminal) return false
        if (items.isNotEmpty()) insertItemsIgnore(items)
        val total = countItems(batchId)
        updateBatch(
            batch.copy(
                scanPhase = nextScanPhase,
                scanNextUrl = nextScanUrl,
                scanCollectedInPhase = nextCollectedInPhase,
                discoveredCount = total,
                updatedAt = now,
            ),
        )
        return true
    }

    private suspend fun BatchDownloadEntity.withRecountedStats(
        batchId: Long,
        now: Long,
        failedOverride: Int? = null,
    ): BatchDownloadEntity = copy(
        discoveredCount = countItems(batchId),
        completedCount = countItemsByStatus(batchId, BatchDownloadItemEntity.STATUS_DONE),
        skippedCount = countItemsByStatus(batchId, BatchDownloadItemEntity.STATUS_SKIPPED),
        failedCount = failedOverride ?: countItemsByStatus(batchId, BatchDownloadItemEntity.STATUS_FAILED),
        updatedAt = now,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePublishedEntry(entry: DownloadEntryEntity)

    // 关闭“跳过已有”时，只有本批成功记录能阻止重启后再次导出，须与文件索引原子提交。
    @Transaction
    suspend fun publishItem(
        item: BatchDownloadItemEntity,
        generation: Int,
        attempt: Int,
        entry: DownloadEntryEntity,
    ): Boolean {
        require(entry.targetType == item.targetType && entry.targetId == item.targetId &&
            entry.format == item.format && entry.scopeKey == item.scopeKey)
        require(entry.status == DownloadEntryEntity.STATUS_DONE && entry.activeBatchId == null)
        if (!recordItemOutcomeIfGeneration(
                item.batchId, generation, item, BatchDownloadItemEntity.STATUS_DONE, attempt, null,
            )
        ) return false
        savePublishedEntry(entry)
        return true
    }

    // 只有未完成条目能转换一次终态。与计数同事务提交，续跑和批次收尾再按实表核对。
    @Transaction
    suspend fun recordItemOutcomeIfGeneration(
        batchId: Long,
        expectedGeneration: Int,
        item: BatchDownloadItemEntity,
        newStatus: String,
        attemptCount: Int,
        lastError: String?,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val batch = getBatch(batchId) ?: return false
        if (batch.runGeneration != expectedGeneration || batch.isTerminal || item.batchId != batchId) return false
        if (updateUnfinishedItem(batchId, item.id, newStatus, attemptCount, lastError, now) == 0) return false
        val counts = BatchCounts(batch.completedCount, batch.skippedCount, batch.failedCount).record(newStatus)
        updateBatch(
            batch.copy(
                completedCount = counts.completed,
                skippedCount = counts.skipped,
                failedCount = counts.failed,
                updatedAt = now,
            ),
        )
        return true
    }

    /** 仅对当前处于活跃态的批次标取消并推进代次，防止过期通知取消动作覆写已完成批次。 */
    @Transaction
    suspend fun markBatchCancelledIfActive(
        batchId: Long,
        requiredOwnerAccountId: Long? = null,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val batch = getBatch(batchId) ?: return false
        if (!batch.isActive) return false
        if (requiredOwnerAccountId != null && batch.ownerAccountId != requiredOwnerAccountId) return false
        markUnfinishedItemsCancelled(batchId, now)
        updateBatch(
            batch.copy(
                status = BatchDownloadEntity.STATUS_CANCELLED,
                activeLockKey = null,
                runGeneration = batch.runGeneration + 1,
                currentItemTitle = null,
                nextRetryAt = null,
            ).withRecountedStats(batchId, now),
        )
        return true
    }

    /** 条件暂停（鉴权失效）：校验批次仍活跃且代次一致，避免旧快照把已完成批次改回 paused_auth。 */
    @Transaction
    suspend fun pauseBatchForAuthIfActive(
        batchId: Long,
        expectedGeneration: Int? = null,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val batch = getBatch(batchId) ?: return false
        if (!batch.isActive || batch.status == BatchDownloadEntity.STATUS_PAUSED_AUTH) return false
        if (expectedGeneration != null && batch.runGeneration != expectedGeneration) return false
        resetRunningItemsToPending(batchId, now)
        updateBatch(
            batch.copy(
                status = BatchDownloadEntity.STATUS_PAUSED_AUTH,
                runGeneration = batch.runGeneration + 1,
                lastErrorCode = BatchDownloadEntity.ERROR_AUTH_EXPIRED,
                currentItemTitle = null,
                nextRetryAt = null,
                updatedAt = now,
            ),
        )
        return true
    }

    @Transaction
    suspend fun markBatchTerminalIfGeneration(
        batchId: Long,
        expectedGeneration: Int,
        terminalStatus: String,
        errorCode: String?,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val batch = getBatch(batchId) ?: return false
        if (batch.runGeneration != expectedGeneration || batch.isTerminal) return false
        updateBatch(
            batch.copy(
                status = terminalStatus,
                activeLockKey = null,
                currentItemTitle = null,
                lastErrorCode = errorCode,
                nextRetryAt = null,
            ).withRecountedStats(batchId, now),
        )
        return true
    }

    /**
     * 准备恢复/重试（覆盖 `PARTIAL_FAILED`、`FAILED` 含未扫完或待下项、`PAUSED_AUTH`）：
     * 递增代次、清零续跑计数并获取活跃锁；返回新代次，不可重试返回 null。
     */
    @Transaction
    suspend fun prepareResumeOrRetry(
        batchId: Long,
        ownerAccountId: Long,
        initialStatus: String,
        now: Long = System.currentTimeMillis(),
    ): Int? {
        val batch = getBatch(batchId) ?: return null
        if (batch.ownerAccountId != ownerAccountId) return null
        val stage = BatchStage.entries.firstOrNull { it.name.equals(batch.status, ignoreCase = true) }
        if (stage?.canResume(allowAuth = true) != true) return null

        val lockKey = BatchDownloadEntity.activeLockKey(batch.ownerAccountId, batch.targetUserId)
        val existing = getActiveByLockKey(lockKey)
        if (existing != null && existing.id != batchId) return null

        resetRunningItemsToPending(batchId, now)
        resetFailedItemsToPending(batchId, now)
        val hasScanWork = batch.scanPhase != BatchDownloadEntity.PHASE_DONE
        val hasPendingItems = countItemsByStatus(batchId, BatchDownloadItemEntity.STATUS_PENDING) > 0
        if (!hasScanWork && !hasPendingItems) return null

        val newGeneration = batch.runGeneration + 1
        updateBatch(
            batch.copy(
                status = initialStatus,
                activeLockKey = lockKey,
                runGeneration = newGeneration,
                continuationCount = 0,
                currentItemTitle = null,
                lastErrorCode = null,
                nextRetryAt = null,
                dismissed = 0,
            ).withRecountedStats(batchId, now, failedOverride = 0),
        )
        return newGeneration
    }

    /** 入队失败回滚：恢复入队前状态与锁，防止留下占锁无任务的僵尸批次。 */
    @Transaction
    suspend fun rollbackEnqueueFailure(
        batchId: Long,
        expectedGeneration: Int,
        fallbackStatus: String,
        fallbackLockKey: String?,
        errorCode: String?,
        now: Long = System.currentTimeMillis(),
    ) {
        val batch = getBatch(batchId) ?: return
        if (batch.runGeneration != expectedGeneration) return
        updateBatch(
            batch.copy(
                status = fallbackStatus,
                activeLockKey = fallbackLockKey,
                lastErrorCode = errorCode,
                nextRetryAt = null,
                updatedAt = now,
            ),
        )
    }
}
