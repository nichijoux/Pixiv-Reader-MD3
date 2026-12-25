package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadProgressEntity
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

data class DownloadWithProgress(@Embedded val entry: DownloadEntryEntity, val liveProgress: Int?)

data class DownloadFileRef(
    val targetType: String,
    val targetId: Long,
    val format: String,
    val scopeKey: String,
    val localPath: String?,
)

// 等待续跑和暂停的批次可能已释放下载行，仍需保护断点。
private const val FILE_REFS = """
    SELECT targetType, targetId, format, scopeKey, localPath FROM download_entry
    UNION ALL
    SELECT i.targetType, i.targetId, i.format, i.scopeKey, NULL AS localPath
    FROM batch_download_item i JOIN batch_download b ON b.id = i.batchId
    WHERE b.activeLockKey IS NOT NULL AND i.status IN ('pending', 'running')
"""

data class DownloadTaskKey(
    val targetType: String,
    val targetId: Long,
    val format: String,
    val scopeKey: String,
) {
    constructor(row: DownloadStatusRow) : this(row.targetType, row.targetId, row.format, row.scopeKey)
    constructor(entry: DownloadEntryEntity) : this(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
    constructor(row: DownloadProgressEntity) : this(row.targetType, row.targetId, row.format, row.scopeKey)
}

private const val PROGRESS_JOIN =
    " FROM download_entry e LEFT JOIN download_progress p " +
        "ON e.targetType = p.targetType AND e.targetId = p.targetId AND e.format = p.format " +
        "AND e.scopeKey = p.scopeKey AND e.status = 'downloading' "

@Dao
interface DownloadEntryDao {

    @Query(
        """SELECT targetType, targetId, format, scopeKey, localPath FROM download_entry
        WHERE targetType = 'novel' AND format = :format AND targetId > 0
          AND (localPath IN (:paths) OR (:documentSuffix != '' AND substr(localPath, -length(:documentSuffix)) = :documentSuffix))""",
    )
    suspend fun publishedBooks(format: String, paths: List<String>, documentSuffix: String): List<DownloadFileRef>

    @Query(FILE_REFS)
    suspend fun fileRefs(): List<DownloadFileRef>

    @Query("SELECT * FROM (" + FILE_REFS + ") WHERE targetType = :type AND targetId = :id")
    suspend fun fileRefs(type: String, id: Long): List<DownloadFileRef>

    @Query("SELECT * FROM download_entry WHERE activeBatchId = :batchId")
    suspend fun batchEntries(batchId: Long): List<DownloadEntryEntity>

    // 暂停时保留归属，恢复可以续传，之后主动取消也仍能定位文件。
    @Query("UPDATE download_entry SET status = 'pending' WHERE activeBatchId = :batchId AND status = 'downloading'")
    suspend fun pauseBatchEntries(batchId: Long)

    @Query("SELECT * FROM download_entry WHERE status IN ('pending','downloading') AND activeBatchId IS NULL")
    suspend fun activeStandaloneEntries(): List<DownloadEntryEntity>

    @Query(
        "SELECT e.targetType, e.targetId, e.format, e.status, e.title, e.scopeKey, " +
            "COALESCE(p.progress, e.progress) AS progress, e.activeBatchId, " +
            "CASE WHEN e.targetType = 'novel' THEN e.localPath END AS publishedNovelPath" + PROGRESS_JOIN +
            "WHERE e.status IN ('pending','downloading') AND e.activeBatchId IS NULL " +
            "ORDER BY e.updatedAt, e.rowid",
    )
    fun observeActiveStatuses(): Flow<List<DownloadStatusRow>>

    @Query(
        "SELECT targetType, targetId, format, status, title, scopeKey, progress, activeBatchId, " +
            "CASE WHEN targetType = 'novel' THEN localPath END AS publishedNovelPath FROM download_entry " +
            "WHERE targetType = :type AND targetId = :targetId AND format = :format AND scopeKey = :scopeKey " +
            "AND status IN ('done','failed') AND activeBatchId IS NULL",
    )
    suspend fun terminalStatus(type: String, targetId: Long, format: String, scopeKey: String): DownloadStatusRow?

    @Query(
        "SELECT e.*, p.progress AS liveProgress" + PROGRESS_JOIN +
            "WHERE e.targetId = :targetId AND e.targetType = :type AND e.format = :format AND e.scopeKey = :scopeKey",
    )
    suspend fun getWithProgress(type: String, targetId: Long, format: String, scopeKey: String): DownloadWithProgress?

    suspend fun get(type: String, targetId: Long, format: String = "", scopeKey: String = ""): DownloadEntryEntity? {
        val row = getWithProgress(type, targetId, format, scopeKey) ?: return null
        return row.liveProgress?.let { row.entry.copy(progress = it) } ?: row.entry
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntryEntity)

    @Query(
        "INSERT OR REPLACE INTO download_progress(targetType, targetId, format, scopeKey, progress) " +
            "SELECT e.targetType, e.targetId, e.format, e.scopeKey, :progress" + PROGRESS_JOIN +
            "WHERE e.targetType = :type AND e.targetId = :targetId AND e.format = :format AND e.scopeKey = :scopeKey " +
            "AND e.status = 'downloading' AND e.activeBatchId IS :activeBatchId " +
            "AND COALESCE(p.progress, e.progress) != :progress",
    )
    suspend fun updateProgress(
        type: String,
        targetId: Long,
        format: String,
        progress: Int,
        scopeKey: String = "",
        activeBatchId: Long? = null,
    )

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
    suspend fun discardOrphanWork(ids: List<Long>? = null) {
        for (id in ids ?: orphanBatchIds()) {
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
            clearInactiveProgress()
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

    @Query(
        "DELETE FROM download_progress WHERE NOT EXISTS (" +
            "SELECT 1 FROM download_entry e WHERE e.targetType = download_progress.targetType " +
            "AND e.targetId = download_progress.targetId AND e.format = download_progress.format " +
            "AND e.scopeKey = download_progress.scopeKey AND e.status = 'downloading')",
    )
    suspend fun clearInactiveProgress()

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

    @Transaction
    suspend fun markFailedForBatchItem(
        type: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
        batchId: Long,
        updatedAt: Long = System.currentTimeMillis(),
    ): Int {
        val entry = get(type, targetId, format, scopeKey) ?: return 0
        if (entry.activeBatchId != batchId || entry.status == DownloadEntryEntity.STATUS_DONE) return 0
        upsert(entry.copy(status = DownloadEntryEntity.STATUS_FAILED, activeBatchId = null, updatedAt = updatedAt))
        return 1
    }
}
