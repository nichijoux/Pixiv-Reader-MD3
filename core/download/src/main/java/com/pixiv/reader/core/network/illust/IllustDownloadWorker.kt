package com.pixiv.reader.core.network.illust

import com.pixiv.reader.core.download.IllustWorkExecutor
import com.pixiv.reader.core.common.download.pageNumber

import android.content.Context
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.ArtifactKey
import com.pixiv.reader.core.download.DownloadFailure
import com.pixiv.reader.core.download.ClaimOutcome
import com.pixiv.reader.core.download.DownloadWorkerEntryPoint
import com.pixiv.reader.core.download.DownloadQueue
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException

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
        val executor = entryPoint.illustWorkExecutor()
        val downloadEntryDao = entryPoint.downloadEntryDao()
        val claimRegistry = entryPoint.downloadClaimRegistry()
        val artifactKey = ArtifactKey.illust(illustId, scopeKey)

        val outcome = claimRegistry.withClaim(artifactKey) {
            entryPoint.downloadAccountGuard().run(tags, TARGET_TYPE, illustId, scopeKey = scopeKey) {
                val failure = DownloadFailure.forAttempt(runAttemptCount)
                try {
                    executor.downloadById(
                        illustId = illustId,
                        pageIndex = pageIndex,
                        scopeKey = scopeKey,
                    )
                    Result.success()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "插画下载失败 illustId=$illustId", e)
                    val existing = downloadEntryDao.get(TARGET_TYPE, illustId, scopeKey = scopeKey)
                    if (existing != null && existing.activeBatchId == null && existing.status != DownloadEntryEntity.STATUS_DONE) {
                        runCatching {
                            downloadEntryDao.upsert(existing.copy(
                                status = failure.status,
                                payloadJson = DownloadQueue.withPageIndex(existing.payloadJson, pageIndex),
                                updatedAt = System.currentTimeMillis(),
                            ))
                        }
                    }
                    failure.result()
                }
            }
        }
        return when (outcome) {
            ClaimOutcome.Busy -> Result.retry()
            is ClaimOutcome.Acquired -> outcome.value
        }
    }

    companion object {
        private const val TAG = "IllustDownloadWorker"

        /** 下载索引目标类型（与下载管理页/完成通知器的插画枚举值一致）。 */
        const val TARGET_TYPE = "illust"
        const val KEY_ILLUST_ID = "illustId"
        const val KEY_PAGE_INDEX = "pageIndex"
        const val KEY_SCOPE = "scopeKey"
    }
}
