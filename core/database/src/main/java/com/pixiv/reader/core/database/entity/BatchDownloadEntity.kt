package com.pixiv.reader.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 用户批量下载批次主表。
 * [activeLockKey] 在非终态时设为 `"$ownerAccountId:$targetUserId"`、终态置 null，
 * 借 SQLite UNIQUE 允许多 NULL 的特性在数据库层防止同账号同作者重复创建活跃批次。
 */
@Entity(
    tableName = "batch_download",
    indices = [
        Index(
            value = ["activeLockKey"],
            unique = true,
            name = "index_batch_download_activeLockKey",
        ),
        Index("ownerAccountId", "dismissed"),
        Index("updatedAt"),
    ],
)
data class BatchDownloadEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val ownerAccountId: Long,
    val targetUserId: Long,
    val targetUserName: String,
    val targetUserAvatarUrl: String? = null,
    val activeLockKey: String? = null,
    val configJson: String,
    val status: String = STATUS_QUEUED,
    val workId: String? = null,
    val scanPhase: String = "",
    val scanNextUrl: String? = null,
    val scanCollectedInPhase: Int = 0,
    val discoveredCount: Int = 0,
    val completedCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val currentItemTitle: String? = null,
    val lastErrorCode: String? = null,
    val nextRetryAt: Long? = null,
    /** 执行代次：每次启动/取消/重试递增，条件更新校验代次防旧 Worker 或旧通知回写覆写新状态。 */
    val runGeneration: Int = 1,
    /** 跨段续跑次数上限保护，防持久限流或游标环无限续排。 */
    val continuationCount: Int = 0,
    /** 已发送汇总通知的最大代次；-1 表示当前代次未通知，重试新代次后自动可再通知。 */
    val notifiedGeneration: Int = -1,
    val dismissed: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val processedCount: Int
        get() = completedCount + skippedCount + failedCount

    val isActive: Boolean
        get() = isActiveStatus(status)

    val isTerminal: Boolean
        get() = isTerminalStatus(status)

    companion object {
        const val STATUS_QUEUED = "queued"
        const val STATUS_WAITING_NETWORK = "waiting_network"
        const val STATUS_SCANNING = "scanning"
        const val STATUS_RUNNING = "running"
        const val STATUS_WAITING_RETRY = "waiting_retry"
        const val STATUS_PAUSED_AUTH = "paused_auth"
        const val STATUS_DONE = "done"
        const val STATUS_PARTIAL_FAILED = "partial_failed"
        const val STATUS_CANCELLED = "cancelled"
        const val STATUS_FAILED = "failed"

        const val PHASE_ILLUST = "illust"
        const val PHASE_MANGA = "manga"
        const val PHASE_NOVEL = "novel"
        const val PHASE_DONE = "done"

        const val ERROR_RATE_LIMITED = "RATE_LIMITED"
        const val ERROR_AUTH_EXPIRED = "AUTH_EXPIRED"
        const val ERROR_DISK_LOW = "DISK_LOW"
        const val ERROR_SAF_REVOKED = "SAF_REVOKED"
        const val ERROR_SCAN_STALLED = "SCAN_STALLED"
        const val ERROR_NETWORK = "NETWORK"

        val ACTIVE_STATUSES: Set<String> = setOf(
            STATUS_QUEUED,
            STATUS_WAITING_NETWORK,
            STATUS_SCANNING,
            STATUS_RUNNING,
            STATUS_WAITING_RETRY,
            STATUS_PAUSED_AUTH,
        )

        val TERMINAL_STATUSES: Set<String> = setOf(
            STATUS_DONE,
            STATUS_PARTIAL_FAILED,
            STATUS_CANCELLED,
            STATUS_FAILED,
        )

        fun isActiveStatus(status: String): Boolean = status in ACTIVE_STATUSES

        fun isTerminalStatus(status: String): Boolean = status in TERMINAL_STATUSES

        fun activeLockKey(ownerAccountId: Long, targetUserId: Long): String =
            "$ownerAccountId:$targetUserId"
    }
}
