package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.common.model.ReadingSource
import com.pixiv.reader.core.common.model.newerRecords
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

data class ProgressTimestamp(val novelId: Long, val updatedAt: Long)
data class ReadingFile(@Embedded val entry: ReadingProgressEntity, val localPath: String?)

@Dao
interface ReadingProgressDao {

    @Query("SELECT * FROM reading_progress WHERE novelId = :novelId AND sourceKey = :sourceKey")
    suspend fun getByNovel(novelId: Long, sourceKey: String = ""): ReadingProgressEntity?

    // 在线按系列选最新一章后再判断是否未读完；本地按实际文件独立续读。
    // 已发布的旧文件在重新导出期间仍可用，故以 localPath 而非任务状态为准。
    @Query(
        """
        WITH latest AS (
            SELECT seriesId, MAX(updatedAt) AS updatedAt
            FROM reading_progress
            WHERE sourceKey = '' AND seriesId != 0
            GROUP BY seriesId
        )
        SELECT p.*, d.localPath FROM reading_progress p
        LEFT JOIN download_entry d ON d.targetType = 'novel' AND d.targetId = p.novelId
          AND d.format IN ('TXT', 'EPUB', 'MARKDOWN') AND TRIM(d.localPath) != ''
          AND (
              (d.scopeKey != 'partial' AND p.sourceKey = d.format || ':' || d.scopeKey)
              OR (d.scopeKey = 'partial' AND p.sourceKey = (
                  SELECT old.sourceKey FROM reading_progress old
                  WHERE old.novelId = d.targetId AND old.sourceKey LIKE d.format || ':partial:%'
                  ORDER BY old.updatedAt DESC, old.sourceKey LIMIT 1
              ))
          )
        WHERE p.percentage < 100 AND p.charOffset > 0 AND (
            (p.sourceKey = '' AND (p.seriesId = 0 OR p.novelId IN (
                SELECT MAX(n.novelId) FROM reading_progress AS n
                JOIN latest ON n.seriesId = latest.seriesId AND n.updatedAt = latest.updatedAt
                WHERE n.sourceKey = ''
                GROUP BY n.seriesId
            )))
            OR d.localPath IS NOT NULL
        )
        ORDER BY p.updatedAt DESC, p.novelId DESC, p.sourceKey
        LIMIT :limit OFFSET :offset
        """,
    )
    fun observeRecentUnfinished(limit: Int, offset: Int = 0): Flow<List<ReadingFile>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReadingProgressEntity)

    @Query(
        """SELECT EXISTS(SELECT 1 FROM download_entry WHERE targetType='novel' AND targetId=:id
           AND format=:format AND scopeKey=:scope AND localPath=:path)""",
    )
    suspend fun stillPublished(id: Long, format: String, scope: String, path: String): Boolean

    // 选择文件后记录可能已删除或重新发布，核对与写入之间不得穿插替换。
    @Transaction
    suspend fun saveSelectedBook(entry: ReadingProgressEntity, book: DownloadFileRef) {
        val path = book.localPath?.takeIf { it.isNotBlank() } ?: return
        if (book.targetType != "novel" || book.targetId != entry.novelId) return
        val key = "${book.format}:${book.scopeKey}"
        if (book.scopeKey == "partial") {
            if (!entry.sourceKey.startsWith("$key:") || entry.sourceKey.length == key.length + 1) return
        } else if (entry.sourceKey != key) return
        if (stillPublished(book.targetId, book.format, book.scopeKey, path)) upsert(entry)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ReadingProgressEntity>)

    @Query("SELECT novelId, updatedAt FROM reading_progress WHERE sourceKey = '' AND novelId IN (:ids)")
    suspend fun onlineTimestamps(ids: List<Long>): List<ProgressTimestamp>

    @Transaction
    suspend fun mergeOnlineProgress(entries: List<ReadingProgressEntity>) {
        // 避开旧版 SQLite 的 999 个绑定参数上限，比较与写入必须在同一事务内。
        for (batch in entries.asSequence().chunked(900)) {
            val online = batch.filter { it.sourceKey.isEmpty() }
            if (online.isEmpty()) continue
            val local = onlineTimestamps(online.map { it.novelId }).associate { it.novelId to it.updatedAt }
            val latest = online.newerRecords(local, { it.novelId }, { it.updatedAt }, replaceOnEqual = true)
            if (latest.isNotEmpty()) upsertAll(latest)
        }
    }

    @Transaction
    suspend fun takeOnlineProgress(entry: ReadingProgressEntity?): List<ReadingProgressEntity> {
        if (entry == null) {
            val snapshot = getAllOnline()
            if (snapshot.isNotEmpty()) clearOnlineProgress()
            return snapshot
        }
        if (entry.sourceKey.isNotEmpty()) return emptyList()
        if (entry.seriesId > 0L) {
            val snapshot = getOnlineBySeries(entry.seriesId)
            deleteOnlineBySeries(entry.seriesId)
            return snapshot
        }
        val snapshot = getByNovel(entry.novelId) ?: return emptyList()
        deleteOnlineByNovel(entry.novelId)
        return listOf(snapshot)
    }

    /** 本地只移除该格式、该分册的进度；不删除文件或其它同 ID 的来源。 */
    @Transaction
    suspend fun takeReadingProgress(entry: ReadingProgressEntity): List<ReadingProgressEntity> {
        if (ReadingSource.from(entry.sourceKey) == ReadingSource.ONLINE) return takeOnlineProgress(entry)
        val current = getByNovel(entry.novelId, entry.sourceKey) ?: return emptyList()
        delete(current)
        return listOf(current)
    }

    @Transaction
    suspend fun restoreReadingProgress(entries: List<ReadingProgressEntity>) {
        mergeOnlineProgress(entries)
        for (entry in entries) {
            if (entry.sourceKey.isEmpty()) continue
            val current = getByNovel(entry.novelId, entry.sourceKey)
            if (current == null || current.updatedAt < entry.updatedAt) upsert(entry)
        }
    }

    @Delete
    suspend fun delete(entity: ReadingProgressEntity)

    @Query("SELECT * FROM reading_progress WHERE sourceKey = ''")
    suspend fun getAllOnline(): List<ReadingProgressEntity>

    @Query("SELECT * FROM reading_progress WHERE sourceKey = '' AND seriesId = :seriesId")
    suspend fun getOnlineBySeries(seriesId: Long): List<ReadingProgressEntity>

    @Query("DELETE FROM reading_progress WHERE sourceKey = '' AND novelId = :novelId")
    suspend fun deleteOnlineByNovel(novelId: Long)

    @Query("DELETE FROM reading_progress WHERE sourceKey = '' AND seriesId = :seriesId")
    suspend fun deleteOnlineBySeries(seriesId: Long)

    @Query("DELETE FROM reading_progress WHERE sourceKey = ''")
    suspend fun clearOnlineProgress()
}
