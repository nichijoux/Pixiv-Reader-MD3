package com.pixiv.reader.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 批量下载子条目：按页持久化扫描结果与执行状态，支持进程被杀或系统暂停后无损续跑与「重试失败」。
 */
@Entity(
    tableName = "batch_download_item",
    foreignKeys = [
        ForeignKey(
            entity = BatchDownloadEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(
            value = ["batchId", "artifactKey"],
            unique = true,
            name = "index_batch_download_item_batchId_artifactKey",
        ),
        Index(
            value = ["batchId", "status", "orderIndex"],
            name = "index_batch_download_item_batchId_status_orderIndex",
        ),
    ],
)
data class BatchDownloadItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val batchId: Long,
    val orderIndex: Int,
    val artifactKey: String,
    val targetType: String,
    val targetId: Long,
    val format: String = "",
    val scopeKey: String = "",
    val title: String = "",
    val expectedPageCount: Int = 0,
    val metaJson: String? = null,
    val status: String = STATUS_PENDING,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_RUNNING = "running"
        const val STATUS_DONE = "done"
        const val STATUS_SKIPPED = "skipped"
        const val STATUS_FAILED = "failed"
        const val STATUS_CANCELLED = "cancelled"
    }
}
