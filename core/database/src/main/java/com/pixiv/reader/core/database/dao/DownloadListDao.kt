package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadProgressEntity
import kotlinx.coroutines.flow.Flow

data class DownloadFormatRow(val targetType: String, val format: String)

// 先用覆盖索引选出窗口内的 rowid，避免排序时读出所有作品的大图和章节快照。
private const val PAGE_QUERY = """
    SELECT e.* FROM (
        SELECT rowid AS rid, updatedAt,
               CASE status WHEN 'done' THEN 2 WHEN 'failed' THEN 1 ELSE 0 END AS priority
        FROM download_entry
        WHERE targetType IN (:types) AND (:format IS NULL OR format = :format)
            AND (:priority IS NULL OR CASE status WHEN 'done' THEN 2 WHEN 'failed' THEN 1 ELSE 0 END = :priority)
        ORDER BY priority, updatedAt DESC, rid DESC
        LIMIT :limit OFFSET :offset
    ) AS page JOIN download_entry e ON e.rowid = page.rid
    ORDER BY page.priority, page.updatedAt DESC, page.rid DESC
"""

@Dao
interface DownloadListDao {
    @Query("SELECT * FROM download_progress")
    fun observeProgress(): Flow<List<DownloadProgressEntity>>

    @Query("SELECT DISTINCT targetType, format FROM download_entry ORDER BY targetType, format")
    fun observeFormats(): Flow<List<DownloadFormatRow>>

    @Query(PAGE_QUERY)
    fun observePage(
        types: List<String>,
        format: String?,
        priority: Int?,
        limit: Int,
        offset: Int = 0,
    ): Flow<List<DownloadEntryEntity>>

    @Query(PAGE_QUERY)
    suspend fun page(
        types: List<String>,
        format: String?,
        priority: Int?,
        limit: Int,
        offset: Int = 0,
    ): List<DownloadEntryEntity>
}
