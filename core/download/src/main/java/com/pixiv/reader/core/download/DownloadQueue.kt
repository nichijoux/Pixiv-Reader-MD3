package com.pixiv.reader.core.download

import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
    // 页码只描述本次下载范围，不能从作品总页数或已下载的文件推断。
    private const val DOWNLOAD_PAGE = "downloadPageIndex"

    internal fun withPageIndex(payload: String?, index: Int?): String? {
        if (index == null || index < 0) return payload
        val snapshot = payload?.let { JsonParser.parseString(it).asJsonObject } ?: JsonObject()
        snapshot.addProperty(DOWNLOAD_PAGE, index)
        return snapshot.toString()
    }

    internal fun retryPageIndex(payload: String?): Int? {
        if (payload == null) return null
        val value = JsonParser.parseString(payload).asJsonObject.get(DOWNLOAD_PAGE) ?: return null
        // 已标记为单页的记录若损坏，拒绝重试，避免扩大到整部作品。
        require(value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
        return value.asString.toInt().also { require(it >= 0) }
    }


    private const val TAG_PREFIX = "pixiv_download"
    private const val OWNER_PREFIX = "pixiv_owner:"

    fun ownerTag(uid: Long) = "$OWNER_PREFIX$uid"

    internal fun owner(tags: Set<String>) = tags.firstOrNull { it.startsWith(OWNER_PREFIX) }
        ?.removePrefix(OWNER_PREFIX)?.toLongOrNull()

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
                ),
            )
    })
        .setConstraints(networkConstraints())
        .addTag(workTag)
        .addTag(ownerTag(ownerUid))
        .build()
}
