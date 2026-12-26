package com.pixiv.reader.app.download

import com.pixiv.reader.core.download.AuthorScan
import com.pixiv.reader.core.download.firstPhase
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.userRequest
import com.pixiv.reader.core.network.feed.userArtwork
import com.pixiv.reader.core.network.feed.userBooks
import com.pixiv.reader.core.download.fromJson
import android.content.Context
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import android.os.StatFs
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.common.download.ownsDownload
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchItemResult
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.download.AuthorBatchRun
import com.pixiv.reader.core.download.BatchStop
import com.pixiv.reader.core.download.ScanCursor
import com.pixiv.reader.core.download.existingBatchItem
import com.pixiv.reader.core.download.BatchPublication
import com.pixiv.reader.core.download.BatchNovelExporter
import com.pixiv.reader.core.download.whileAccountActive
import com.pixiv.reader.core.download.BatchWorkerEntryPoint
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.download.ClaimOutcome
import com.pixiv.reader.core.download.IntegrityResult
import com.pixiv.reader.core.download.RateLimitSource
import com.pixiv.reader.core.download.UserWorksPaginator
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * 用户作品批量下载编排 Worker（单逻辑批次 + 代次受控的分段续跑）：
 * - 全程核验 `runGeneration` 与当前登录账号，避免过期 Worker 覆盖取消/重试/换号状态；
 * - 认领采用唯一令牌且零挂起进 `try/finally`，失败/暂停/冷却正确收尾 `download_entry` 不留僵尸下载行；
 * - 区分 App API 鉴权失效与 CDN 403、区分旧文件失权与当前 SAF 目录失权。
 */
class UserBatchDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!applicationContext.canStartBackgroundWork()) return Result.retry()
        val batchId = inputData.getLong(KEY_BATCH_ID, 0L)
        if (batchId <= 0L) return Result.failure()

        val ep = EntryPointAccessors.fromApplication(applicationContext, BatchWorkerEntryPoint::class.java)
        val batchDao = ep.batchDownloadDao()
        val entryDao = ep.downloadEntryDao()
        val repo = ep.pixivRepository()
        val sessionRepo = ep.sessionRepository()
        val illustExecutor = ep.illustWorkExecutor()
        val novelExporter = ep.batchNovelExporter()
        val claimRegistry = ep.downloadClaimRegistry()
        val rateLimiter = ep.downloadRateLimiter()
        val integrityChecker = ep.downloadIntegrityChecker()
        val launcher = ep.batchDownloadLauncher()

        val startedAtMs = System.currentTimeMillis()
        val batch = batchDao.getBatch(batchId) ?: return Result.success()
        if (batch.isTerminal || batch.status == BatchDownloadEntity.STATUS_PAUSED_AUTH) {
            return Result.success()
        }
        val expectedGen = inputData.getInt(KEY_GENERATION, batch.runGeneration)
        if (batch.runGeneration != expectedGen) return Result.success()

        val spec = BatchDownloadSpec.fromJson(batch.configJson)
        if (spec == null) {
            batchDao.markBatchTerminalIfGeneration(
                batchId, expectedGen, BatchDownloadEntity.STATUS_FAILED, BatchDownloadEntity.ERROR_NETWORK,
            )
            return Result.success()
        }

        val owner = batch.ownerAccountId
        val login = sessionRepo.session.snapshot().generation
        fun currentOwner() = ownsDownload(owner, sessionRepo.session.loggedInUid, sessionRepo.session.snapshot().generation == login)

        suspend fun ensureOwnerOrPause(): Boolean {
            if (currentOwner()) return true
            pauseForAuth(batchDao, entryDao, batchId, expectedGen)
            return false
        }

        suspend fun deferContinuation(delayMs: Long, errorCode: String? = null) {
            launcher.scheduleContinuationIfGeneration(batchId, expectedGen, spec.options.unmeteredOnly, delayMs, errorCode)
        }

        suspend fun validGeneration() = isGenerationValid(batchDao, batchId, expectedGen)
        val run = AuthorBatchRun(
            current = ::ensureOwnerOrPause,
            validGeneration = ::validGeneration,
            attempts = MAX_ATTEMPTS,
            pageInterval = PAGE_SCAN_DELAY_MS,
            budget = { pages ->
                when {
                    isSegmentBudgetExceeded(startedAtMs) || (pages != null && pages >= MAX_SCAN_PAGES_PER_SEGMENT) ->
                        BatchStop(BatchStage.WAITING_RETRY, delayMs = SEGMENT_CONTINUE_DELAY_MS)
                    pages == null && !hasEnoughDiskSpace(applicationContext.filesDir) ->
                        BatchStop(BatchStage.FAILED, BatchIssue.DISK_LOW)
                    else -> null
                }
            },
            stop = { end ->
                when (end.stage) {
                    BatchStage.PAUSED_AUTH -> pauseForAuth(batchDao, entryDao, batchId, expectedGen)
                    BatchStage.WAITING_RETRY -> deferContinuation(end.delayMs, end.issue?.name)
                    else -> batchDao.markBatchTerminalIfGeneration(
                        batchId, expectedGen, end.stage.name.lowercase(),
                        end.issue?.name ?: BatchDownloadEntity.ERROR_NETWORK.takeIf { end.stage == BatchStage.FAILED },
                    )
                }
            },
        )
        if (!ensureOwnerOrPause()) return Result.success()
        if (batch.scanPhase != BatchDownloadEntity.PHASE_DONE) {
            if (!batchDao.startPhaseIfGeneration(batchId, expectedGen, BatchDownloadEntity.STATUS_SCANNING)) {
                return Result.success()
            }
            val scanner = AuthorScan(spec.targetUserId, spec.options, batchDao.artifactKeys(batchId).toMutableSet())
            var order = (batchDao.maxOrderIndex(batchId) ?: -1) + 1
            val phase = batch.scanPhase.ifBlank { spec.options.firstPhase() }
            val scanned = run.scan(
                scanner, start = ScanCursor(phase, batch.scanNextUrl, batch.scanCollectedInPhase),
                beforePage = { rateLimiter.awaitOrDefer(RateLimitSource.APP_API) },
                read = { query, cursor, visited ->
                    val request = requireNotNull(query.userRequest(owner))
                    // 部分旧响应缺作者字段。仍由已校验作者和作品类型的目录限定范围。
                    repo.request {
                        if (request.list == UserList.NOVELS) {
                            val page = userBooks(request, cursor.url, allowMissingAuthor = true)
                            UserWorksPaginator.novels(scanner, cursor, page.items, page.nextPageUrl, visited)
                        } else {
                            val page = userArtwork(request, cursor.url, allowMissingAuthor = true)
                            UserWorksPaginator.illustrations(scanner, cursor, page.items, page.nextPageUrl, visited)
                        }
                    }
                },
                retry = { error, attempt ->
                    Log.w(TAG, "扫描作品列表失败 batchId=$batchId attempt=$attempt", error)
                    rateLimiter.retry(error, RateLimitSource.APP_API, attempt, lastScanAttempt = attempt >= MAX_ATTEMPTS)
                },
            ) { page ->
                val entries = UserWorksPaginator.toEntities(batchId, order, page.items)
                order += entries.size
                batchDao.appendScannedPageIfGeneration(
                    batchId, expectedGen, entries, page.nextPhase, page.nextUrl, page.nextCollectedInPhase,
                )
            }
            if (!scanned) return Result.success()
        }

        if (!validGeneration() || !ensureOwnerOrPause()) return Result.success()
        if (batchDao.countItems(batchId) == 0) {
            batchDao.markBatchTerminalIfGeneration(batchId, expectedGen, BatchDownloadEntity.STATUS_DONE, null)
            return Result.success()
        }
        if (!batchDao.startPhaseIfGeneration(batchId, expectedGen, BatchDownloadEntity.STATUS_RUNNING)) {
            return Result.success()
        }
        run.download(
            next = { batchDao.getNextPendingItem(batchId) },
            failures = { batchDao.countItemsByStatus(batchId, BatchDownloadItemEntity.STATUS_FAILED) },
        ) process@{ item ->
            val source = if (item.targetType == "novel") RateLimitSource.APP_API else RateLimitSource.IMAGE_CDN
            val wait = rateLimiter.awaitOrDefer(source)
            if (wait > 0L) {
                deferContinuation(wait, BatchDownloadEntity.ERROR_RATE_LIMITED)
                return@process false
            }
            suspend fun record(status: String, count: Int, error: String? = null) =
                batchDao.recordItemOutcomeIfGeneration(batchId, expectedGen, item, status, count, error)
            suspend fun busy() = record(BatchDownloadItemEntity.STATUS_FAILED, item.attemptCount + 1, "ARTIFACT_BUSY")

            val claim = claimRegistry.withClaim(item.artifactKey, retryCount = 3, retryDelayMs = 1_500L) {
                if (!validGeneration() || !ensureOwnerOrPause()) return@withClaim false
                val old = entryDao.get(item.targetType, item.targetId, item.format, item.scopeKey)
                val occupied = old != null && old.activeBatchId != batchId &&
                    (old.activeBatchId != null || old.status == DownloadEntryEntity.STATUS_PENDING ||
                        old.status == DownloadEntryEntity.STATUS_DOWNLOADING)
                // Room 将本批发布和计数放进同一事务，仍待处理的条目不可能持有本批已提交回执。
                val previous = existingBatchItem(occupied, BatchItemResult.FAILED, false, spec.options.skipExisting) {
                    val integrity = when (item.targetType) {
                        "illust" -> integrityChecker.checkIllust(old, item.expectedPageCount)
                        "novel" -> integrityChecker.checkNovel(old)
                        else -> IntegrityResult.MISSING
                    }
                    integrity == IntegrityResult.COMPLETE
                }
                if (previous == BatchItemResult.FAILED) return@withClaim busy()
                if (previous != null) return@withClaim record(previous.status, item.attemptCount)
                if (!batchDao.startItemIfGeneration(batchId, expectedGen, item)) return@withClaim false

                val refreshedPages = mutableSetOf<Int>()
                try {
                    run.item(
                        previous = item.attemptCount,
                        execute = { attempt ->
                            val publication = BatchPublication(batchId) { entry ->
                                check(batchDao.publishItem(item, expectedGen, attempt, entry))
                            }
                            whileAccountActive(sessionRepo.activeUid, owner, ::currentOwner) {
                                executeSingleItem(
                                    item, publication, !spec.options.skipExisting, refreshedPages, illustExecutor, novelExporter,
                                )
                                BatchItemResult.SAVED
                            }
                        },
                        retry = { error, attempt ->
                            Log.w(TAG, "批量子项下载失败 batchId=$batchId key=${item.artifactKey} attempt=$attempt", error)
                            rateLimiter.retry(error, source, attempt)
                        },
                        pause = { reason, count ->
                            record(BatchDownloadItemEntity.STATUS_PENDING, count)
                            when (reason.issue) {
                                BatchIssue.SAF_REVOKED -> entryDao.discardBatchWork(batchId, item)
                                BatchIssue.RATE_LIMITED -> entryDao.pauseBatchEntries(batchId)
                                else -> Unit
                            }
                        },
                    ) { result, attempt, message ->
                        if (result == BatchItemResult.SAVED) {
                            delay(if (item.targetType == "novel") NOVEL_ITEM_DELAY_MS else ILLUST_ITEM_DELAY_MS)
                        } else {
                            entryDao.markFailedForBatchItem(item.targetType, item.targetId, item.format, item.scopeKey, batchId)
                            record(result.status, attempt, message)
                        }
                    }
                } catch (e: CancellationException) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        if (batchDao.getBatch(batchId)?.status == BatchDownloadEntity.STATUS_CANCELLED) {
                            ep.downloadStorage().cleanClaimedItem(batchId, item.targetType, item.targetId, item.format, item.scopeKey)
                        } else {
                            entryDao.pauseBatchEntries(batchId)
                        }
                    }
                    throw e
                }
            }
            when (claim) {
                ClaimOutcome.Busy -> busy()
                is ClaimOutcome.Acquired -> claim.value
            }
        }
        return Result.success()
    }

    private suspend fun executeSingleItem(
        item: BatchDownloadItemEntity,
        batch: BatchPublication,
        forceOverwrite: Boolean,
        refreshedPages: MutableSet<Int>,
        illustExecutor: com.pixiv.reader.core.download.IllustWorkExecutor,
        novelExporter: BatchNovelExporter,
    ) {
        when (item.targetType) {
            "illust" -> illustExecutor.downloadById(
                illustId = item.targetId,
                cached = UserWorksPaginator.decodeIllustMeta(item.metaJson),
                batch = batch,
                forceOverwrite = forceOverwrite,
                expectedPageCount = item.expectedPageCount,
                refreshedPages = refreshedPages,
            )
            "novel" -> novelExporter.export(item.targetId, item.format, batch)
            else -> error("unsupported targetType=${item.targetType}")
        }
    }

    private suspend fun isGenerationValid(
        batchDao: com.pixiv.reader.core.database.dao.BatchDownloadDao,
        batchId: Long,
        expectedGen: Int,
    ): Boolean {
        val current = batchDao.getBatch(batchId) ?: return false
        return current.isActive && current.runGeneration == expectedGen
    }

    private suspend fun pauseForAuth(
        batchDao: com.pixiv.reader.core.database.dao.BatchDownloadDao,
        entryDao: com.pixiv.reader.core.database.dao.DownloadEntryDao,
        batchId: Long,
        expectedGen: Int,
    ) {
        if (batchDao.pauseBatchForAuthIfActive(batchId, expectedGen)) {
            entryDao.pauseBatchEntries(batchId)
        }
    }

    private fun isSegmentBudgetExceeded(startedAtMs: Long): Boolean =
        System.currentTimeMillis() - startedAtMs >= SEGMENT_TIME_BUDGET_MS

    private fun hasEnoughDiskSpace(dir: File): Boolean = runCatching {
        StatFs(dir.path).availableBytes >= MIN_FREE_DISK_BYTES
    }.getOrDefault(true)

    companion object {
        private const val TAG = "UserBatchWorker"
        const val KEY_BATCH_ID = "batchId"
        const val KEY_GENERATION = "runGeneration"

        private const val SEGMENT_TIME_BUDGET_MS = 6 * 60_000L
        private const val SEGMENT_CONTINUE_DELAY_MS = 5_000L
        private const val PAGE_SCAN_DELAY_MS = 350L
        private const val ILLUST_ITEM_DELAY_MS = 250L
        private const val NOVEL_ITEM_DELAY_MS = 500L
        private const val MAX_ATTEMPTS = 3
        private const val MAX_SCAN_PAGES_PER_SEGMENT = 80
        private const val MIN_FREE_DISK_BYTES = 100L * 1024L * 1024L
    }
}
