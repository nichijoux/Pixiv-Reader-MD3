package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.pixiv.reader.core.common.model.missingRecords
import com.pixiv.reader.core.common.model.searchTerm
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import kotlinx.coroutines.flow.Flow

data class KeywordTimestamp(val keyword: String, val timestamp: Long)

@Dao
interface SearchHistoryDao {

    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Query("SELECT keyword, MAX(searchedAt) AS timestamp FROM search_history GROUP BY keyword")
    suspend fun latestTimestamps(): List<KeywordTimestamp>

    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC, id DESC")
    suspend fun getAll(): List<SearchHistoryEntity>

    @Query("DELETE FROM search_history WHERE keyword = :keyword")
    suspend fun deleteByKeyword(keyword: String)

    @Query("DELETE FROM search_history WHERE keyword IN (:keywords)")
    suspend fun deleteByKeywords(keywords: List<String>)

    @Query("SELECT EXISTS(SELECT 1 FROM search_history WHERE keyword = :keyword)")
    suspend fun contains(keyword: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SearchHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SearchHistoryEntity>)

    /** 原子先删旧再插实现关键词去重置顶，防并发空窗。 */
    @Transaction
    suspend fun replaceTop(entity: SearchHistoryEntity) {
        val keyword = searchTerm(entity.keyword) ?: return
        deleteByKeyword(keyword)
        upsert(entity.copy(keyword = keyword))
    }

    @Query("DELETE FROM search_history WHERE id = :id AND keyword = :keyword AND searchedAt = :stamp")
    suspend fun delete(id: Long, keyword: String, stamp: Long): Int

    @Transaction
    suspend fun takeAll(): List<SearchHistoryEntity> {
        val snapshot = getAll()
        if (snapshot.isNotEmpty()) clearAll()
        return snapshot
    }

    @Transaction
    suspend fun restoreRemoved(snapshot: List<SearchHistoryEntity>) {
        val first = snapshot.firstOrNull() ?: return
        if (snapshot.size == 1) {
            if (!contains(first.keyword)) upsert(first.copy(id = 0))
            return
        }
        val present = latestTimestamps().map { it.keyword }
        upsertAll(snapshot.missingRecords(present) { it.keyword }.map { it.copy(id = 0) })
    }

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}
