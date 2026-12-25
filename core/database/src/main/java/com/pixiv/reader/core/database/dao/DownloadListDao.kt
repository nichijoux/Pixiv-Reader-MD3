package com.pixiv.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.common.download.LEGACY_PARTIAL_SCOPE
import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.common.download.retryChapterIds
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadProgressEntity
import kotlinx.coroutines.flow.Flow

data class DownloadFormatRow(val targetType: String, val format: String)

data class NovelExportRow(
    val targetId: Long,
    val seriesId: Long?,
    val format: String,
    val scopeKey: String,
    val status: String,
    val legacySelection: String?,
) {
    fun exportTarget(): DownloadTarget? {
        if (scopeKey.isEmpty()) return DownloadTarget("novel", targetId, format, "")
        val id = seriesId ?: return null
        val range = when (scopeKey) {
            "series" -> ""
            LEGACY_PARTIAL_SCOPE -> retryChapterIds(legacySelection)?.let { novelScopeKey(id, it) } ?: return null
            else -> scopeKey
        }
        return DownloadTarget("series", id, format, range)
    }
}

private const val QUEUE_PRIORITY = "CASE status WHEN 'done' THEN 2 WHEN 'failed' THEN 1 WHEN 'cancelled' THEN 1 ELSE 0 END"

// 先用覆盖索引选出窗口内的 rowid，避免排序时读出所有作品的大图和章节快照。
private const val PAGE_QUERY = """
    SELECT e.* FROM (
        SELECT rowid AS rid, updatedAt,
               $QUEUE_PRIORITY AS priority
        FROM download_entry
        WHERE targetType IN (:types) AND (:format IS NULL OR format = :format)
            AND (:priority IS NULL OR $QUEUE_PRIORITY = :priority)
        ORDER BY priority, updatedAt DESC, rid DESC
        LIMIT :limit OFFSET :offset
    ) AS page JOIN download_entry e ON e.rowid = page.rid
    ORDER BY page.priority, page.updatedAt DESC, page.rid DESC
"""

@Dao
interface DownloadListDao {
    // 详情只关心状态变化。旧 partial 需要选章快照，其他行不读正文元数据和高频进度。
    @Query(
        "SELECT targetId, seriesId, format, scopeKey, status, " +
            "CASE WHEN scopeKey = 'partial' THEN payloadJson END AS legacySelection FROM download_entry " +
            "WHERE targetType = 'novel' AND status IN ('pending','downloading','failed','cancelled') " +
            "AND ((scopeKey = '' AND targetId = :novelId) OR (scopeKey != '' AND seriesId = :seriesId)) " +
            "ORDER BY updatedAt DESC",
    )
    fun observeNovelExports(novelId: Long?, seriesId: Long?): Flow<List<NovelExportRow>>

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
