package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import kotlinx.coroutines.flow.Flow

data class TargetTimestamp(val targetType: String, val targetId: Long, val timestamp: Long)

@Dao
interface BrowseHistoryDao {
    @Query("SELECT targetType, targetId, MAX(viewedAt) AS timestamp FROM browse_history GROUP BY targetType, targetId")
    suspend fun latestTimestamps(): List<TargetTimestamp>

    @Query("SELECT * FROM browse_history ORDER BY viewedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<BrowseHistoryEntity>>

    @Query("SELECT * FROM browse_history WHERE targetType = :type ORDER BY viewedAt DESC, id DESC LIMIT :limit")
    fun observeByType(type: String, limit: Int = 100): Flow<List<BrowseHistoryEntity>>

    @Query("SELECT * FROM browse_history WHERE targetType = :type AND targetId = :targetId LIMIT 1")
    suspend fun get(type: String, targetId: Long): BrowseHistoryEntity?

    @Query("DELETE FROM browse_history WHERE targetType = :type AND targetId = :targetId")
    suspend fun deleteByTarget(type: String, targetId: Long)

    @Query("DELETE FROM browse_history WHERE targetType = :type AND targetId IN (:ids)")
    suspend fun deleteByTargets(type: String, ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BrowseHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<BrowseHistoryEntity>)

    /** 原子先删旧再插实现去重置顶，避免并发竞态丢记录。 */
    @Transaction
    suspend fun replaceTop(entity: BrowseHistoryEntity) {
        deleteByTarget(entity.targetType, entity.targetId)
        upsert(entity)
    }

    @Delete
    suspend fun delete(entity: BrowseHistoryEntity)

    @Query("SELECT * FROM browse_history WHERE targetType = :type ORDER BY viewedAt DESC, id DESC")
    suspend fun getByType(type: String): List<BrowseHistoryEntity>

    @Transaction
    suspend fun takeByType(type: String): List<BrowseHistoryEntity> {
        val snapshot = getByType(type)
        if (snapshot.isNotEmpty()) clearByType(type)
        return snapshot
    }

    @Query("SELECT targetId FROM browse_history WHERE targetType = :type")
    suspend fun targetIds(type: String): List<Long>

    @Transaction
    suspend fun restoreRemoved(snapshot: List<BrowseHistoryEntity>) {
        val first = snapshot.firstOrNull() ?: return
        if (snapshot.size == 1) {
            if (get(first.targetType, first.targetId) == null) upsert(first.copy(id = 0))
            return
        }
        // 清空后重新访问的记录优先。旧库可能有重复项，快照按时间倒序保留最新一项。
        val seen = targetIds(first.targetType).toMutableSet()
        val missing = snapshot.mapNotNull {
            require(it.targetType == first.targetType)
            if (seen.add(it.targetId)) it.copy(id = 0) else null
        }
        upsertAll(missing.asReversed())
    }

    @Query("SELECT * FROM browse_history")
    suspend fun getAll(): List<BrowseHistoryEntity>

    @Query("DELETE FROM browse_history WHERE targetType = :type")
    suspend fun clearByType(type: String)

    @Query("DELETE FROM browse_history")
    suspend fun clearAll()
}
