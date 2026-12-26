package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.DEFAULT_BATCH_LIMIT
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.common.model.batchName

data class BatchDownloadSpec(
    val targetUserId: Long,
    val targetUserName: String,
    val targetUserAvatarUrl: String?,
    val options: UserBatchOptions,
) {
    constructor(user: AuthorInfo, options: UserBatchOptions) : this(user.id, user.batchName, user.avatar, options)

    constructor(
        targetUserId: Long,
        targetUserName: String,
        targetUserAvatarUrl: String? = null,
        includeIllust: Boolean = true,
        includeManga: Boolean = true,
        includeNovel: Boolean = true,
        novelFormat: String = "EPUB",
        maxPerCategory: Int = DEFAULT_BATCH_LIMIT,
        skipExisting: Boolean = true,
        excludeR18: Boolean = false,
        unmeteredOnly: Boolean = true,
    ) : this(
        targetUserId, targetUserName, targetUserAvatarUrl,
        UserBatchOptions(
            includeIllust, includeManga, includeNovel, novelFormat, maxPerCategory, skipExisting, excludeR18, unmeteredOnly,
        ),
    )

    fun progress(id: Long, stage: BatchStage = BatchStage.QUEUED) = BatchProgress(
        id, targetUserId, targetUserName, targetUserAvatarUrl, options.unmeteredOnly, status = stage,
    )

    companion object
}

sealed interface BatchStartResult {
    data class Started(val batchId: Long) : BatchStartResult
    data class AlreadyActive(val batchId: Long) : BatchStartResult
    data object NotLoggedIn : BatchStartResult
    data object EmptySelection : BatchStartResult
    data class Failed(val reason: String) : BatchStartResult
}
