package com.pixiv.reader.core.network.illust

import com.pixiv.reader.core.download.IllustWorkExecutor

import android.content.Context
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
        val illustId = inputData.getLong(KEY_ILLUST_ID, 0L)
        val pageIndex = inputData.getLong(KEY_PAGE_INDEX, -1L).toInt()
        if (illustId <= 0L) return Result.failure()

        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            DownloadWorkerEntryPoint::class.java,
        )
        val executor = entryPoint.illustWorkExecutor()
        val downloadEntryDao = entryPoint.downloadEntryDao()
        val claimRegistry = entryPoint.downloadClaimRegistry()
        val artifactKey = ArtifactKey.illust(illustId)

        val outcome = claimRegistry.withClaim(artifactKey) {
            entryPoint.downloadAccountGuard().run(tags, TARGET_TYPE, illustId) {
                val failure = DownloadFailure.forAttempt(runAttemptCount)
                try {
                    executor.downloadById(
                        illustId = illustId,
                        pageIndex = pageIndex,
                        activeBatchId = null,
                    )
                    Result.success()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "插画下载失败 illustId=$illustId", e)
                    val existing = runCatching { downloadEntryDao.get(TARGET_TYPE, illustId) }.getOrNull()
                    if (existing?.activeBatchId == null) {
                        runCatching {
                            downloadEntryDao.upsert(
                                DownloadEntryEntity(
                                    targetId = illustId,
                                    targetType = TARGET_TYPE,
                                    title = existing?.title.orEmpty(),
                                    coverUrl = existing?.coverUrl,
                                    localPath = existing?.localPath,
                                    status = failure.status,
                                    progress = existing?.progress ?: 0,
                                    pageCount = existing?.pageCount ?: 0,
                                    width = existing?.width ?: 0,
                                    height = existing?.height ?: 0,
                                    payloadJson = DownloadQueue.withPageIndex(existing?.payloadJson, pageIndex),
                                    activeBatchId = null,
                                    authorId = existing?.authorId,
                                    authorName = existing?.authorName,
                                ),
                            )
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
    }
}
