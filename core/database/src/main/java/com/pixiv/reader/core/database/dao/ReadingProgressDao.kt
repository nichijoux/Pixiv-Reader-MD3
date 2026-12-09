package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingProgressDao {

    @Query("SELECT * FROM reading_progress WHERE novelId = :novelId AND sourceKey = :sourceKey")
    suspend fun getByNovel(novelId: Long, sourceKey: String = ""): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ReadingProgressEntity>>

    @Query(
        """
        SELECT progress.* FROM reading_progress AS progress
        WHERE progress.sourceKey = '' AND progress.percentage < 100 AND progress.charOffset > 0
          AND (progress.seriesId = 0 OR NOT EXISTS (
              SELECT 1 FROM reading_progress AS newer
              WHERE newer.sourceKey = '' AND newer.seriesId = progress.seriesId
                AND (newer.updatedAt > progress.updatedAt
                    OR (newer.updatedAt = progress.updatedAt AND newer.novelId > progress.novelId))
          ))
        ORDER BY progress.updatedAt DESC, progress.novelId DESC
        LIMIT :limit
        """,
    )
    fun observeRecentUnfinished(limit: Int): Flow<List<ReadingProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReadingProgressEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ReadingProgressEntity>)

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
