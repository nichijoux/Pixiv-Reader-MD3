package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

data class ProgressTimestamp(val novelId: Long, val updatedAt: Long)

@Dao
interface ReadingProgressDao {

    @Query("SELECT * FROM reading_progress WHERE novelId = :novelId AND sourceKey = :sourceKey")
    suspend fun getByNovel(novelId: Long, sourceKey: String = ""): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ReadingProgressEntity>>

    // 先按系列选最新记录，同时间取较大 ID，再判断是否未读完，避免已读系列重新出现。
    @Query(
        """
        WITH latest AS (
            SELECT seriesId, MAX(updatedAt) AS updatedAt
            FROM reading_progress
            WHERE sourceKey = '' AND seriesId != 0
            GROUP BY seriesId
        )
        SELECT * FROM reading_progress
        WHERE sourceKey = '' AND percentage < 100 AND charOffset > 0
          AND (seriesId = 0 OR novelId IN (
              SELECT MAX(p.novelId) FROM reading_progress AS p
              JOIN latest ON p.seriesId = latest.seriesId AND p.updatedAt = latest.updatedAt
              WHERE p.sourceKey = ''
              GROUP BY p.seriesId
          ))
        ORDER BY updatedAt DESC, novelId DESC
        LIMIT :limit
        """,
    )
    fun observeRecentUnfinished(limit: Int): Flow<List<ReadingProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReadingProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ReadingProgressEntity>)

    @Query("SELECT novelId, updatedAt FROM reading_progress WHERE sourceKey = '' AND novelId IN (:ids)")
    suspend fun onlineTimestamps(ids: List<Long>): List<ProgressTimestamp>

    @Transaction
    suspend fun mergeOnlineProgress(entries: List<ReadingProgressEntity>) {
        // 避开旧版 SQLite 的 999 个绑定参数上限，比较与写入必须在同一事务内。
        for (batch in entries.asSequence().chunked(900)) {
            val latest = HashMap<Long, ReadingProgressEntity>()
            for (entry in batch) {
                if (entry.sourceKey.isNotEmpty()) continue
                val previous = latest[entry.novelId]
                if (previous == null || entry.updatedAt >= previous.updatedAt) latest[entry.novelId] = entry
            }
            if (latest.isEmpty()) continue
            for (saved in onlineTimestamps(latest.keys.toList())) {
                if (saved.updatedAt > latest.getValue(saved.novelId).updatedAt) latest.remove(saved.novelId)
            }
            if (latest.isNotEmpty()) upsertAll(latest.values.toList())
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
