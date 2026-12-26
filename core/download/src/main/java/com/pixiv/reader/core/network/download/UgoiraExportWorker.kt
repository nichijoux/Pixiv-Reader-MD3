package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.download.DownloadWorkerEntryPoint

import android.content.Context
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException

/** 动图导出后台 Worker（经 EntryPoint 取依赖）；临时失败有限重试并复用已下载 zip 与解压帧。 */
class UgoiraExportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!applicationContext.canStartBackgroundWork()) return Result.retry()
        val illustId = inputData.getLong(KEY_ILLUST_ID, 0L)
        val format = UgoiraExportFormat.from(inputData.getString(KEY_FORMAT))
        if (illustId <= 0L) return Result.failure()
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            DownloadWorkerEntryPoint::class.java
        )
        val target = DownloadTarget("ugoira", illustId, format.format, "")
        return entryPoint.downloadAccountGuard().run(tags, target, runAttemptCount) { failure ->
            // 详情仅作卡片快照，拉取失败不阻断导出。
            val illust = try {
                entryPoint.pixivRepository().api.getIllust(illustId).illust
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            entryPoint.ugoiraExporter().export(illustId, format, illust, failure).getOrThrow()
            Result.success()
        }
    }

    companion object {
        const val KEY_ILLUST_ID = "illustId"
        const val KEY_FORMAT = "format"
    }
}
