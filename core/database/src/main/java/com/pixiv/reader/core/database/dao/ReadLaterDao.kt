package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.common.model.missingRecords
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import kotlinx.coroutines.flow.Flow

/** 轻量目标键投影，避开 `payloadJson` 大列供卡片集合态判重。 */
data class ReadLaterTargetRow(
    val targetType: String,
    val targetId: Long,
)

@Dao
interface ReadLaterDao {
    @Query("SELECT targetType, targetId, addedAt AS timestamp FROM read_later")
    suspend fun latestTimestamps(): List<TargetTimestamp>

    @Query("SELECT targetType, targetId FROM read_later")
    fun observeAllTargets(): Flow<List<ReadLaterTargetRow>>

    @Query("""
        SELECT c.* FROM read_later c WHERE c.targetType IN (:types) AND NOT EXISTS (
            SELECT 1 FROM read_later n WHERE n.targetType IN (:types) AND n.targetId = c.targetId
                AND (n.addedAt > c.addedAt OR (n.addedAt = c.addedAt AND n.id > c.id))
        ) ORDER BY c.addedAt DESC, c.id DESC
    """)
    fun observeTypes(types: List<String>): Flow<List<ReadLaterEntity>>

    fun observeByType(type: String) = observeTypes(StoredCategory.aliases(type))

    @Query("SELECT * FROM read_later WHERE targetType IN (:types) AND targetId = :targetId ORDER BY addedAt DESC, id DESC LIMIT 1")
    suspend fun getByTypes(types: List<String>, targetId: Long): ReadLaterEntity?

    suspend fun get(type: String, targetId: Long) = getByTypes(StoredCategory.aliases(type), targetId)

    @Query("DELETE FROM read_later WHERE targetType IN (:types) AND targetId = :targetId")
    suspend fun deleteByTarget(types: List<String>, targetId: Long)

    @Query("DELETE FROM read_later WHERE targetType IN (:types) AND targetId IN (:ids)")
    suspend fun deleteByTargets(types: List<String>, ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReadLaterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ReadLaterEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(entities: List<ReadLaterEntity>)

    @Query("SELECT targetId FROM read_later WHERE targetType IN (:types)")
    suspend fun targetIds(types: List<String>): List<Long>

    @Transaction
    suspend fun restoreRemoved(snapshot: List<ReadLaterEntity>) {
        val first = snapshot.firstOrNull() ?: return
        if (snapshot.size == 1) {
            if (get(first.targetType, first.targetId) == null) insertMissing(snapshot)
            return
        }
        val types = StoredCategory.aliases(first.targetType)
        require(snapshot.all { it.targetType in types })
        insertMissing(snapshot.missingRecords(targetIds(types)) { it.targetId })
    }

    /** 原子先删旧再插实现去重置顶，防唯一索引冲突与并发空窗。 */
    @Transaction
    suspend fun replaceTop(entity: ReadLaterEntity) {
        deleteByTarget(StoredCategory.aliases(entity.targetType), entity.targetId)
        upsert(entity)
    }

    /** 菜单依据打开时的状态设置目标。原记录已被其他页面改动时跳过重复操作。 */
    @Transaction
    suspend fun change(item: ReadLaterEntity, enabled: Boolean): ReadLaterEntity? {
        val current = get(item.targetType, item.targetId)
        if ((current != null) == enabled) return null
        if (enabled) {
            replaceTop(item)
            return get(item.targetType, item.targetId)
        }
        deleteByTarget(StoredCategory.aliases(item.targetType), item.targetId)
        return current
    }

    @Transaction
    suspend fun undoChange(row: ReadLaterEntity, added: Boolean) {
        if (!added) restoreRemoved(listOf(row))
        else if (get(row.targetType, row.targetId) == row) deleteByTarget(listOf(row.targetType), row.targetId)
    }

    @Query("SELECT * FROM read_later WHERE targetType IN (:types) ORDER BY addedAt DESC, id DESC")
    suspend fun getByTypes(types: List<String>): List<ReadLaterEntity>

    suspend fun getByType(type: String) = getByTypes(StoredCategory.aliases(type))

    @Transaction
    suspend fun takeByType(type: String): List<ReadLaterEntity> {
        val snapshot = getByType(type)
        if (snapshot.isNotEmpty()) clearByTypes(StoredCategory.aliases(type))
        return snapshot
    }

    @Query("SELECT * FROM read_later")
    suspend fun getAll(): List<ReadLaterEntity>

    @Query("DELETE FROM read_later WHERE targetType IN (:types)")
    suspend fun clearByTypes(types: List<String>)
}
