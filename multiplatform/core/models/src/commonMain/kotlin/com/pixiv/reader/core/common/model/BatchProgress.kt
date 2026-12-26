package com.pixiv.reader.core.common.model

const val DEFAULT_BATCH_LIMIT = 20

val AuthorInfo.batchName get() = name.orEmpty().ifBlank { id.toString() }

data class UserBatchOptions(
    val includeIllust: Boolean,
    val includeManga: Boolean,
    val includeNovel: Boolean,
    val novelFormat: String,
    val maxPerCategory: Int,
    val skipExisting: Boolean,
    val excludeR18: Boolean,
    val unmeteredOnly: Boolean,
) {
    val phases: List<String> get() = buildList {
        if (includeIllust) add("illust")
        if (includeManga) add("manga")
        if (includeNovel) add("novel")
    }

    inline fun initialStage(online: Boolean, unmetered: () -> Boolean) =
        if (online && (!unmeteredOnly || unmetered())) BatchStage.QUEUED else BatchStage.WAITING_NETWORK

    val validSelection: Boolean get() = (includeIllust || includeManga || includeNovel) &&
        maxPerCategory in 1..100 && (!includeNovel || novelFormat in batchFormats)
}

private val batchFormats = setOf("TXT", "EPUB", "PDF", "MARKDOWN", "DOCX")

enum class BatchItemResult(val status: String) {
    SAVED("done"), SKIPPED("skipped"), FAILED("failed"),
}

data class BatchCounts(val completed: Int, val skipped: Int, val failed: Int) {
    // 仅在宿主确认本条是首次提交后调用，退避和暂停不改变三项计数。
    fun record(status: String): BatchCounts = when (status) {
        BatchItemResult.SAVED.status -> copy(completed = completed + 1)
        BatchItemResult.SKIPPED.status -> copy(skipped = skipped + 1)
        BatchItemResult.FAILED.status -> copy(failed = failed + 1)
        else -> this
    }
}

fun finishedBatch(failedCount: Int) = if (failedCount > 0) BatchStage.PARTIAL_FAILED else BatchStage.DONE

fun BatchStage.canResume(allowAuth: Boolean = false): Boolean =
    this == BatchStage.FAILED || this == BatchStage.PARTIAL_FAILED || (allowAuth && this == BatchStage.PAUSED_AUTH)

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
