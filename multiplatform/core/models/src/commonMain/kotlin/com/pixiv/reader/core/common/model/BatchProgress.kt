package com.pixiv.reader.core.common.model

data class UserBatchOptions(
    val includeIllust: Boolean,
    val includeManga: Boolean,
    val includeNovel: Boolean,
    val novelFormat: String,
    val maxPerCategory: Int,
    val skipExisting: Boolean,
    val excludeR18: Boolean,
    val unmeteredOnly: Boolean,
)

enum class BatchStage {
    QUEUED, WAITING_NETWORK, SCANNING, RUNNING, WAITING_RETRY, PAUSED_AUTH,
    DONE, PARTIAL_FAILED, CANCELLED, FAILED,
}

enum class BatchIssue { RATE_LIMITED, DISK_LOW, SAF_REVOKED, SCAN_STALLED }

/** 让下载管理页独立于 Room、任务调度器和各平台的持久化格式。 */
data class BatchProgress(
    val id: Long,
    val targetUserId: Long,
    val targetUserName: String,
    val targetUserAvatarUrl: String?,
    val unmeteredOnly: Boolean,
    val status: BatchStage = BatchStage.QUEUED,
    val discoveredCount: Int = 0,
    val completedCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val currentItemTitle: String? = null,
    val lastErrorCode: BatchIssue? = null,
) {
    val processedCount get() = completedCount + skippedCount + failedCount
    val isActive get() = when (status) {
        BatchStage.DONE, BatchStage.CANCELLED, BatchStage.PARTIAL_FAILED, BatchStage.FAILED -> false
        else -> true
    }
}
