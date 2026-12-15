package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.flow.Flow

/**
 * 轻量状态投影（避开 `payloadJson` 大列）。
 * `format` 与 `scopeKey` 为主键列，通知去重必须包含，否则同作品多格式或单本/系列会撞键漏通知。
 */
data class DownloadStatusRow(
    val targetType: String,
    val targetId: Long,
    val format: String,
    val status: String,
    val title: String?,
    val scopeKey: String = "",
    val progress: Int = 0,
    val activeBatchId: Long? = null,
    val publishedNovelPath: String? = null,
)

@Dao
interface DownloadEntryDao {

    @Query("SELECT * FROM download_entry ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<DownloadEntryEntity>>

    @Query(
        "SELECT targetType, targetId, format, status, title, scopeKey, progress, activeBatchId, " +
            "CASE WHEN targetType = 'novel' THEN localPath END AS publishedNovelPath FROM download_entry",
    )
    fun observeAllStatuses(): Flow<List<DownloadStatusRow>>

    @Query("SELECT status FROM download_entry WHERE targetType = :targetType AND targetId = :targetId")
    fun observeStatuses(targetType: String, targetId: Long): Flow<List<String>>

    @Query(
        "SELECT status FROM download_entry WHERE targetType = :targetType AND targetId = :targetId " +
            "AND format = :format AND scopeKey = :scopeKey LIMIT 1",
    )
    fun observeStatus(
        targetType: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
    ): Flow<String?>

    /** 仅测试 fake 覆写保持接口一致，主代码未使用。 */
    @Query("SELECT * FROM download_entry WHERE status = 'done'")
    suspend fun getDone(): List<DownloadEntryEntity>

    @Query(
        "SELECT * FROM download_entry WHERE targetId = :targetId AND targetType = :type " +
            "AND format = :format AND scopeKey = :scopeKey LIMIT 1",
    )
    suspend fun get(type: String, targetId: Long, format: String = "", scopeKey: String = ""): DownloadEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntryEntity)

    @Query(
        "UPDATE download_entry SET progress = :progress, updatedAt = :updatedAt " +
            "WHERE targetType = :type AND targetId = :targetId AND format = :format AND scopeKey = :scopeKey",
    )
    suspend fun updateProgress(type: String, targetId: Long, format: String, progress: Int, updatedAt: Long = System.currentTimeMillis(), scopeKey: String = "")

    @Delete
    suspend fun delete(entity: DownloadEntryEntity)

    /** 仅删除非在途批次归属的行，防止下载页/通知栏删除动作误删已被批次接管的作品。 */
    @Query(
        "DELETE FROM download_entry WHERE targetType = :type AND targetId = :targetId " +
            "AND format = :format AND scopeKey = :scopeKey AND activeBatchId IS NULL",
    )
    suspend fun deleteIfUnowned(
        type: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
    ): Int

    @Query(
        "SELECT DISTINCT activeBatchId FROM download_entry WHERE activeBatchId IS NOT NULL " +
            "AND activeBatchId NOT IN (SELECT id FROM batch_download WHERE activeLockKey IS NOT NULL)",
    )
    suspend fun orphanBatchIds(): List<Long>

    @Query("UPDATE download_entry SET activeBatchId = NULL WHERE activeBatchId = :batchId AND status = 'done'")
    suspend fun detachCompleted(batchId: Long)

    @Transaction
    suspend fun discardOrphanWork() {
        for (id in orphanBatchIds()) {
            discardBatchWork(id)
            detachCompleted(id)
        }
    }

    // 重新导出中断时先释放已有文件的索引，后续删除只清理本次未发布的下载。
    @Transaction
    suspend fun discardBatchWork(batchId: Long, item: BatchDownloadItemEntity? = null) {
        require(item == null || item.batchId == batchId)
        if (item == null || item.targetType == "novel") {
            restorePublishedNovels(batchId, item?.targetId, item?.format, item?.scopeKey)
        }
        if (item == null) {
            deleteUnfinishedByBatch(batchId)
        } else {
            deleteUnfinishedForBatchItem(item.targetType, item.targetId, item.format, item.scopeKey, batchId)
        }
    }

    @Query(
        "UPDATE download_entry SET status = 'done', progress = 100, activeBatchId = NULL " +
            "WHERE activeBatchId = :batchId AND targetType = 'novel' AND localPath IS NOT NULL AND localPath != '' " +
            "AND (:novelId IS NULL OR (targetId = :novelId AND format = :format AND scopeKey = :scopeKey))",
    )
    suspend fun restorePublishedNovels(batchId: Long, novelId: Long?, format: String?, scopeKey: String?)

    @Query("DELETE FROM download_entry WHERE activeBatchId = :batchId AND status != 'done'")
    suspend fun deleteUnfinishedByBatch(batchId: Long)

    @Query(
        "DELETE FROM download_entry WHERE targetType = :type AND targetId = :targetId " +
            "AND format = :format AND scopeKey = :scopeKey AND activeBatchId = :batchId AND status != 'done'",
    )
    suspend fun deleteUnfinishedForBatchItem(
        type: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
        batchId: Long,
    ): Int

    @Query(
        "UPDATE download_entry SET status = 'failed', activeBatchId = NULL, updatedAt = :updatedAt " +
            "WHERE targetType = :type AND targetId = :targetId AND format = :format AND scopeKey = :scopeKey " +
            "AND activeBatchId = :batchId AND status != 'done'",
    )
    suspend fun markFailedForBatchItem(
        type: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
        batchId: Long,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int

    @Query(
        "UPDATE download_entry SET activeBatchId = NULL " +
            "WHERE targetType = :type AND targetId = :targetId AND format = :format AND scopeKey = :scopeKey",
    )
    suspend fun clearActiveBatchId(
        type: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
    )
}
