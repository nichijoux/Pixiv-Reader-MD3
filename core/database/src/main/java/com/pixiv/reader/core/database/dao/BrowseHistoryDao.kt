package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.common.model.missingRecords
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import kotlinx.coroutines.flow.Flow

data class TargetTimestamp(val targetType: String, val targetId: Long, val timestamp: Long)

@Dao
interface BrowseHistoryDao {
    @Query("SELECT targetType, targetId, MAX(viewedAt) AS timestamp FROM browse_history GROUP BY targetType, targetId")
    suspend fun latestTimestamps(): List<TargetTimestamp>

    @Query("SELECT * FROM browse_history ORDER BY viewedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<BrowseHistoryEntity>>

    @Query("""
        SELECT c.* FROM browse_history c WHERE c.targetType IN (:types) AND NOT EXISTS (
            SELECT 1 FROM browse_history n WHERE n.targetType IN (:types) AND n.targetId = c.targetId
                AND (n.viewedAt > c.viewedAt OR (n.viewedAt = c.viewedAt AND n.id > c.id))
        ) ORDER BY c.viewedAt DESC, c.id DESC LIMIT :limit
    """)
    fun observeTypes(types: List<String>, limit: Int): Flow<List<BrowseHistoryEntity>>

    fun observeByType(type: String, limit: Int = 100) = observeTypes(StoredCategory.aliases(type), limit)

    @Query("SELECT * FROM browse_history WHERE targetType IN (:types) AND targetId = :targetId ORDER BY viewedAt DESC, id DESC LIMIT 1")
    suspend fun getByTypes(types: List<String>, targetId: Long): BrowseHistoryEntity?

    suspend fun get(type: String, targetId: Long) = getByTypes(StoredCategory.aliases(type), targetId)

    @Query("DELETE FROM browse_history WHERE targetType IN (:types) AND targetId = :targetId")
    suspend fun deleteByTarget(types: List<String>, targetId: Long)

    @Query("DELETE FROM browse_history WHERE targetType IN (:types) AND targetId IN (:ids)")
    suspend fun deleteByTargets(types: List<String>, ids: List<Long>)

    suspend fun deleteByTargets(type: String, ids: List<Long>) = deleteByTargets(StoredCategory.aliases(type), ids)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BrowseHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<BrowseHistoryEntity>)

    /** 原子先删旧再插实现去重置顶，避免并发竞态丢记录。 */
    @Transaction
    suspend fun replaceTop(entity: BrowseHistoryEntity) {
        deleteByTarget(StoredCategory.aliases(entity.targetType), entity.targetId)
        upsert(entity)
    }

    @Query("SELECT * FROM browse_history WHERE targetType IN (:types) ORDER BY viewedAt DESC, id DESC")
    suspend fun getByTypes(types: List<String>): List<BrowseHistoryEntity>

    suspend fun getByType(type: String) = getByTypes(StoredCategory.aliases(type))

    @Transaction
    suspend fun takeByType(type: String): List<BrowseHistoryEntity> {
        val snapshot = getByType(type)
        if (snapshot.isNotEmpty()) clearByTypes(StoredCategory.aliases(type))
        return snapshot
    }

    @Query("SELECT targetId FROM browse_history WHERE targetType IN (:types)")
    suspend fun targetIds(types: List<String>): List<Long>

    @Transaction
    suspend fun restoreRemoved(snapshot: List<BrowseHistoryEntity>) {
        val first = snapshot.firstOrNull() ?: return
        if (snapshot.size == 1) {
            if (get(first.targetType, first.targetId) == null) upsert(first.copy(id = 0))
            return
        }
        val types = StoredCategory.aliases(first.targetType)
        require(snapshot.all { it.targetType in types })
        upsertAll(snapshot.missingRecords(targetIds(types)) { it.targetId }.map { it.copy(id = 0) })
    }

    @Query("SELECT * FROM browse_history")
    suspend fun getAll(): List<BrowseHistoryEntity>

    @Query("DELETE FROM browse_history WHERE targetType IN (:types)")
    suspend fun clearByTypes(types: List<String>)
}
