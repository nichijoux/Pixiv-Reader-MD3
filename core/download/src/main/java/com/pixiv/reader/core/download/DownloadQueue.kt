package com.pixiv.reader.core.download

import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.download.UgoiraExportWorker

import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import com.pixiv.reader.core.network.illust.IllustDownloadWorker

/** 唯一任务名和账号标签必须兼容升级前已排队的 Worker。 */
object DownloadQueue {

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
