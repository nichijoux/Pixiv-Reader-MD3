package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.download.DownloadPageScope
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.download.UgoiraExportWorker

import androidx.work.Constraints
import androidx.work.ListenableWorker
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import com.pixiv.reader.core.network.illust.IllustDownloadWorker

// Room 与 WorkManager 共用同一次决策，退避期间不能触发终态通知。
enum class DownloadFailure(val status: String) {
    RETRY(DownloadEntryEntity.STATUS_PENDING),
    FINAL(DownloadEntryEntity.STATUS_FAILED);

    fun result(): ListenableWorker.Result = when (this) {
        RETRY -> ListenableWorker.Result.retry()
        FINAL -> ListenableWorker.Result.failure()
    }

    companion object {
        fun forAttempt(runAttemptCount: Int) = if (runAttemptCount < 3) RETRY else FINAL
    }
}

/** 唯一任务名和账号标签必须兼容升级前已排队的 Worker。 */
object DownloadQueue {
    internal fun withPageIndex(payload: String?, index: Int?) = DownloadPageScope.withPageIndex(payload, index)

    internal fun retryPageIndex(payload: String?, scope: String = "") = DownloadPageScope.pageIndex(payload, scope)

    private const val TAG_PREFIX = "pixiv_download"
    private const val OWNER_PREFIX = "pixiv_owner:"

    fun ownerTag(uid: Long) = "$OWNER_PREFIX$uid"

    // 无标签的是旧任务。损坏或冲突的账号标签不能退回当前账号。
    internal fun owner(tags: Set<String>): Long? {
        var owner: Long? = null
        for (tag in tags) {
            if (!tag.startsWith(OWNER_PREFIX)) continue
            if (owner != null) return 0L
            owner = tag.removePrefix(OWNER_PREFIX).toLongOrNull() ?: return 0L
        }
        return owner
    }

    fun networkConstraints(): Constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun workTag(targetType: String, targetId: Long, format: String, scopeKey: String): String =
        "$TAG_PREFIX:$targetType:$targetId:$format:$scopeKey"

    fun buildIllustOrUgoiraWorkRequest(
        targetId: Long,
        isGif: Boolean,
        ugoiraFormat: UgoiraExportFormat = UgoiraExportFormat.MP4,
        workTag: String,
        ownerUid: Long,
        pageIndex: Int? = null,
        scopeKey: String = "",
    ): OneTimeWorkRequest = (if (isGif) {
        OneTimeWorkRequestBuilder<UgoiraExportWorker>().setInputData(
            workDataOf(
                UgoiraExportWorker.KEY_ILLUST_ID to targetId,
                UgoiraExportWorker.KEY_FORMAT to ugoiraFormat.format,
            ),
        )
    } else {
        OneTimeWorkRequestBuilder<IllustDownloadWorker>()
            .setInputData(
                workDataOf(
                    IllustDownloadWorker.KEY_ILLUST_ID to targetId,
                    IllustDownloadWorker.KEY_PAGE_INDEX to (pageIndex?.toLong() ?: -1L),
                    IllustDownloadWorker.KEY_SCOPE to scopeKey,
                ),
            )
    })
        .setConstraints(networkConstraints())
        .addTag(workTag)
        .addTag(ownerTag(ownerUid))
        .build()
}
