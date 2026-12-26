package com.pixiv.reader.core.network.illust

import com.pixiv.reader.core.download.IllustWorkExecutor
import com.pixiv.reader.core.common.download.pageNumber

import android.content.Context
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.download.DownloadWorkerEntryPoint
import com.pixiv.reader.core.download.DownloadQueue
import dagger.hilt.android.EntryPointAccessors

/**
 * 插画下载后台任务（WorkManager）：下载整个作品（全部页）或指定单页到 `filesDir/Downloads/pixiv_{id}/`。
 * 复用 [IllustWorkExecutor] 并以唯一令牌接入 [com.pixiv.reader.core.download.DownloadClaimRegistry]。
 */
class IllustDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!applicationContext.canStartBackgroundWork()) return Result.retry()
        val illustId = inputData.getLong(KEY_ILLUST_ID, 0L)
        val rawPage = inputData.getLong(KEY_PAGE_INDEX, -1L)
        val scopeKey = inputData.getString(KEY_SCOPE).orEmpty()
        if (illustId <= 0L || rawPage !in -1L until Int.MAX_VALUE.toLong()) return Result.failure()
        val pageIndex = rawPage.toInt()
        // 旧版 WorkData 没有范围字段，保留其空键。新任务必须与唯一任务名及页码一致。
        if (scopeKey.isNotEmpty() && (pageNumber(scopeKey) != pageIndex ||
                DownloadQueue.workTag(TARGET_TYPE, illustId, "", scopeKey) !in tags)
        ) return Result.failure()

        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            DownloadWorkerEntryPoint::class.java,
        )
        val target = DownloadTarget(TARGET_TYPE, illustId, "", scopeKey)
        return entryPoint.downloadAccountGuard().run(tags, target, runAttemptCount, pageIndex) {
            entryPoint.illustWorkExecutor().downloadById(illustId, pageIndex, scopeKey)
            Result.success()
        }
    }

    companion object {

        /** 下载索引目标类型（与下载管理页/完成通知器的插画枚举值一致）。 */
        const val TARGET_TYPE = "illust"
        const val KEY_ILLUST_ID = "illustId"
        const val KEY_PAGE_INDEX = "pageIndex"
        const val KEY_SCOPE = "scopeKey"
    }
}
