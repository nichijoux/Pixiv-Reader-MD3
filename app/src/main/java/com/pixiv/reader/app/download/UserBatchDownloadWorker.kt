package com.pixiv.reader.app.download

import android.content.Context
import android.os.StatFs
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.download.BatchDownloadSpec
import com.pixiv.reader.core.network.download.ClaimOutcome
import com.pixiv.reader.core.network.download.DownloadRateLimiter
import com.pixiv.reader.core.network.download.IntegrityResult
import com.pixiv.reader.core.network.download.RateLimitSource
import com.pixiv.reader.core.network.download.UserWorksPaginator
import com.pixiv.reader.feature.novel.data.NovelExportFormat
import com.pixiv.reader.feature.novel.data.SafExportPermissionException
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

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
        val batchId = inputData.getLong(KEY_BATCH_ID, 0L)
        if (batchId <= 0L) return Result.failure()

        val ep = EntryPointAccessors.fromApplication(applicationContext, BatchWorkerEntryPoint::class.java)
        val batchDao = ep.batchDownloadDao()
        val entryDao = ep.downloadEntryDao()
        val repo = ep.pixivRepository()
        val sessionRepo = ep.sessionRepository()
        val illustExecutor = ep.illustWorkExecutor()
        val novelExporter = ep.novelExporter()
        val claimRegistry = ep.downloadClaimRegistry()
        val rateLimiter = ep.downloadRateLimiter()
        val integrityChecker = ep.downloadIntegrityChecker()
        val launcher = ep.batchDownloadLauncher() as? BatchDownloadLauncherImpl

        val startedAtMs = System.currentTimeMillis()
        var batch = batchDao.getBatch(batchId) ?: return Result.success()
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

        if (!isOwnerAccountActive(sessionRepo.session.loggedInUid, batch.ownerAccountId)) {
            pauseForAuth(batchDao, entryDao, batchId, expectedGen)
            return Result.success()
        }

        batchDao.resetRunningItemsToPending(batchId)

        // ── 阶段一：分页扫描作品并持久化游标与条目 ────────────────────────────────
        if (batch.scanPhase != BatchDownloadEntity.PHASE_DONE) {
            batch = batch.copy(
                status = BatchDownloadEntity.STATUS_SCANNING,
                lastErrorCode = null,
                nextRetryAt = null,
                updatedAt = System.currentTimeMillis(),
            )
            batchDao.updateBatch(batch)

            val existingItems = batchDao.getItems(batchId)
            val seenKeys = existingItems.mapTo(mutableSetOf()) { it.artifactKey }
            val visitedUrls = mutableSetOf<String>()
            var nextOrderIndex = (batchDao.maxOrderIndex(batchId) ?: -1) + 1
            var currentPhase = batch.scanPhase.ifBlank { UserWorksPaginator.initialPhase(spec) }
            var currentUrl = batch.scanNextUrl
            var collectedInPhase = batch.scanCollectedInPhase
            var consecutiveScanErrors = 0
            var scannedPagesInSegment = 0

            while (currentPhase != BatchDownloadEntity.PHASE_DONE) {
                currentCoroutineContext().ensureActive()
                if (!isGenerationValid(batchDao, batchId, expectedGen)) return Result.success()
                if (!isOwnerAccountActive(sessionRepo.session.loggedInUid, batch.ownerAccountId)) {
                    pauseForAuth(batchDao, entryDao, batchId, expectedGen)
                    return Result.success()
                }
                if (isSegmentBudgetExceeded(startedAtMs) || scannedPagesInSegment >= MAX_SCAN_PAGES_PER_SEGMENT) {
                    launcher?.scheduleContinuationIfGeneration(
                        batchId = batchId,
                        expectedGeneration = expectedGen,
                        unmeteredOnly = spec.unmeteredOnly,
                        delayMs = SEGMENT_CONTINUE_DELAY_MS,
                        errorCode = null,
                    )
                    return Result.success()
                }
                val deferredCooldown = rateLimiter.awaitOrDefer(RateLimitSource.APP_API)
                if (deferredCooldown > 0L) {
                    launcher?.scheduleContinuationIfGeneration(
                        batchId = batchId,
                        expectedGeneration = expectedGen,
                        unmeteredOnly = spec.unmeteredOnly,
                        delayMs = deferredCooldown,
                        errorCode = BatchDownloadEntity.ERROR_RATE_LIMITED,
                    )
                    return Result.success()
                }
                if (!isOwnerAccountActive(sessionRepo.session.loggedInUid, batch.ownerAccountId)) {
                    pauseForAuth(batchDao, entryDao, batchId, expectedGen)
                    return Result.success()
                }

                currentUrl?.let { visitedUrls.add(it) }
                val outcome = try {
                    val result = when (currentPhase) {
                        BatchDownloadEntity.PHASE_ILLUST -> {
                            val resp = if (currentUrl != null) {
                                repo.api.getNextIllusts(currentUrl)
                            } else {
                                repo.api.getUserIllusts(spec.targetUserId, "illust")
                            }
                            UserWorksPaginator.processIllustPage(
                                spec = spec,
                                currentPhase = currentPhase,
                                currentUrl = currentUrl,
                                collectedInPhase = collectedInPhase,
                                illusts = resp.items,
                                rawNextUrl = resp.nextPageUrl,
                                seenKeys = seenKeys,
                                visitedUrls = visitedUrls,
                            )
                        }
                        BatchDownloadEntity.PHASE_MANGA -> {
                            val resp = if (currentUrl != null) {
                                repo.api.getNextIllusts(currentUrl)
                            } else {
                                repo.api.getUserIllusts(spec.targetUserId, "manga")
                            }
                            UserWorksPaginator.processIllustPage(
                                spec = spec,
                                currentPhase = currentPhase,
                                currentUrl = currentUrl,
                                collectedInPhase = collectedInPhase,
                                illusts = resp.items,
                                rawNextUrl = resp.nextPageUrl,
                                seenKeys = seenKeys,
                                visitedUrls = visitedUrls,
                            )
                        }
                        BatchDownloadEntity.PHASE_NOVEL -> {
                            val resp = if (currentUrl != null) {
                                repo.api.getNextNovels(currentUrl)
                            } else {
                                repo.api.getUserNovels(spec.targetUserId)
                            }
                            UserWorksPaginator.processNovelPage(
                                spec = spec,
                                currentUrl = currentUrl,
                                collectedInPhase = collectedInPhase,
                                novels = resp.items,
                                rawNextUrl = resp.nextPageUrl,
                                seenKeys = seenKeys,
                                visitedUrls = visitedUrls,
                            )
                        }
                        else -> break
                    }
                    consecutiveScanErrors = 0
                    scannedPagesInSegment++
                    result
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val code = DownloadRateLimiter.extractHttpCode(e)
                    val errSource = DownloadRateLimiter.extractSource(e, RateLimitSource.APP_API)
                    if (DownloadRateLimiter.isAppAuthFailure(code, errSource)) {
                        pauseForAuth(batchDao, entryDao, batchId, expectedGen)
                        return Result.success()
                    }
                    if (DownloadRateLimiter.isRateLimitCode(code)) {
                        consecutiveScanErrors++
                        val waitMs = rateLimiter.recordRateLimit(
                            errSource,
                            DownloadRateLimiter.extractRetryAfterMs(e),
                            consecutiveScanErrors,
                        )
                        if (waitMs > DownloadRateLimiter.DEFAULT_MAX_INLINE_WAIT_MS || consecutiveScanErrors >= MAX_SCAN_RETRIES) {
                            launcher?.scheduleContinuationIfGeneration(
                                batchId = batchId,
                                expectedGeneration = expectedGen,
                                unmeteredOnly = spec.unmeteredOnly,
                                delayMs = waitMs,
                                errorCode = BatchDownloadEntity.ERROR_RATE_LIMITED,
                            )
                            return Result.success()
                        }
                        delay(waitMs)
                        continue
                    }
                    consecutiveScanErrors++
                    Log.w(TAG, "扫描作品列表失败 batchId=$batchId phase=$currentPhase attempt=$consecutiveScanErrors", e)
                    if (consecutiveScanErrors < MAX_SCAN_RETRIES) {
                        delay(2_000L * consecutiveScanErrors)
                        continue
                    }
                    batchDao.markBatchTerminalIfGeneration(
                        batchId, expectedGen, BatchDownloadEntity.STATUS_FAILED, BatchDownloadEntity.ERROR_NETWORK,
                    )
                    return Result.success()
                }

                val entities = UserWorksPaginator.toEntities(batchId, nextOrderIndex, outcome.items)
                nextOrderIndex += entities.size
                val persisted = batchDao.appendScannedPageIfGeneration(
                    batchId = batchId,
                    expectedGeneration = expectedGen,
                    items = entities,
                    nextScanPhase = outcome.nextPhase,
                    nextScanUrl = outcome.nextUrl,
                    nextCollectedInPhase = outcome.nextCollectedInPhase,
                )
                if (!persisted) return Result.success()

                if (outcome.stalled) {
                    batchDao.markBatchTerminalIfGeneration(
                        batchId, expectedGen, BatchDownloadEntity.STATUS_FAILED, BatchDownloadEntity.ERROR_SCAN_STALLED,
                    )
                    return Result.success()
                }
                currentPhase = outcome.nextPhase
                currentUrl = outcome.nextUrl
                collectedInPhase = outcome.nextCollectedInPhase
                if (currentPhase != BatchDownloadEntity.PHASE_DONE) {
                    delay(PAGE_SCAN_DELAY_MS)
                }
            }
        }

        // ── 阶段二：串行认领执行作品下载 ────────────────────────────────────────
        batch = batchDao.getBatch(batchId) ?: return Result.success()
        if (batch.isTerminal || batch.runGeneration != expectedGen) return Result.success()

        val totalItems = batchDao.countItems(batchId)
        if (totalItems == 0) {
            batchDao.markBatchTerminalIfGeneration(batchId, expectedGen, BatchDownloadEntity.STATUS_DONE, null)
            return Result.success()
        }

        batchDao.updateBatch(
            batch.copy(
                status = BatchDownloadEntity.STATUS_RUNNING,
                lastErrorCode = null,
                nextRetryAt = null,
                updatedAt = System.currentTimeMillis(),
            ),
        )

        while (true) {
            currentCoroutineContext().ensureActive()
            batch = batchDao.getBatch(batchId) ?: return Result.success()
            if (batch.isTerminal || batch.runGeneration != expectedGen) return Result.success()

            if (!isOwnerAccountActive(sessionRepo.session.loggedInUid, batch.ownerAccountId)) {
                pauseForAuth(batchDao, entryDao, batchId, expectedGen)
                return Result.success()
            }
            if (isSegmentBudgetExceeded(startedAtMs)) {
                launcher?.scheduleContinuationIfGeneration(
                    batchId = batchId,
                    expectedGeneration = expectedGen,
                    unmeteredOnly = spec.unmeteredOnly,
                    delayMs = SEGMENT_CONTINUE_DELAY_MS,
                    errorCode = null,
                )
                return Result.success()
            }
            if (!hasEnoughDiskSpace(applicationContext.filesDir)) {
                batchDao.markBatchTerminalIfGeneration(
                    batchId, expectedGen, BatchDownloadEntity.STATUS_FAILED, BatchDownloadEntity.ERROR_DISK_LOW,
                )
                return Result.success()
            }

            val item = batchDao.getNextPendingItem(batchId) ?: break
            val defaultSource = if (item.targetType == "novel") RateLimitSource.APP_API else RateLimitSource.IMAGE_CDN
            val deferredCooldown = rateLimiter.awaitOrDefer(defaultSource)
            if (deferredCooldown > 0L) {
                launcher?.scheduleContinuationIfGeneration(
                    batchId = batchId,
                    expectedGeneration = expectedGen,
                    unmeteredOnly = spec.unmeteredOnly,
                    delayMs = deferredCooldown,
                    errorCode = BatchDownloadEntity.ERROR_RATE_LIMITED,
                )
                return Result.success()
            }

            // 唯一令牌认领：获取成功立即进入 try/finally，零泄漏窗口
            val claimOutcome = claimRegistry.withClaim(
                artifactKey = item.artifactKey,
                batchId = batchId,
                retryCount = 3,
                retryDelayMs = 1_500L,
            ) {
                // 等待认领结束后再次校验代次与账号归属
                if (!isGenerationValid(batchDao, batchId, expectedGen)) return@withClaim ItemFlow.StopWorker
                if (!isOwnerAccountActive(sessionRepo.session.loggedInUid, batch.ownerAccountId)) {
                    pauseForAuth(batchDao, entryDao, batchId, expectedGen)
                    return@withClaim ItemFlow.StopWorker
                }

                // 认领后再复查完整性；旧产物若权限失效不中止整批，直接按当前导出目录重新导出
                if (spec.skipExisting) {
                    val existing = entryDao.get(item.targetType, item.targetId, item.format, item.scopeKey)
                    val integrity = when (item.targetType) {
                        "illust" -> integrityChecker.checkIllust(existing, item.expectedPageCount)
                        "novel" -> integrityChecker.checkNovel(existing)
                        else -> IntegrityResult.MISSING
                    }
                    if (integrity == IntegrityResult.COMPLETE) {
                        batchDao.recordItemOutcomeIfGeneration(
                            batchId = batchId,
                            expectedGeneration = expectedGen,
                            item = item,
                            newStatus = BatchDownloadItemEntity.STATUS_SKIPPED,
                            attemptCount = item.attemptCount,
                            lastError = null,
                        )
                        return@withClaim ItemFlow.NextItem
                    }
                }

                batch = batchDao.getBatch(batchId) ?: return@withClaim ItemFlow.StopWorker
                if (batch.isTerminal || batch.runGeneration != expectedGen) return@withClaim ItemFlow.StopWorker
                batchDao.updateBatch(
                    batch.copy(
                        currentItemTitle = item.title,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                batchDao.updateItem(
                    item.copy(
                        status = BatchDownloadItemEntity.STATUS_RUNNING,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )

                var attempt = item.attemptCount
                var succeeded = false
                var lastErr: String? = null
                var deferMs: Long? = null
                var authPaused = false
                var safRevoked = false
                val refreshedPages = mutableSetOf<Int>()

                while (attempt < MAX_ITEM_ATTEMPTS && !succeeded) {
                    currentCoroutineContext().ensureActive()
                    if (!isOwnerAccountActive(sessionRepo.session.loggedInUid, batch.ownerAccountId)) {
                        authPaused = true
                        break
                    }
                    attempt++
                    try {
                        executeSingleItem(
                            item = item,
                            batchId = batchId,
                            forceOverwrite = !spec.skipExisting,
                            refreshedPages = refreshedPages,
                            illustExecutor = illustExecutor,
                            novelExporter = novelExporter,
                        )
                        succeeded = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SafExportPermissionException) {
                        safRevoked = true
                        lastErr = e.message
                        break
                    } catch (e: Exception) {
                        lastErr = e.message ?: e::class.java.simpleName
                        val code = DownloadRateLimiter.extractHttpCode(e)
                        val errSource = DownloadRateLimiter.extractSource(e, defaultSource)
                        if (DownloadRateLimiter.isAppAuthFailure(code, errSource)) {
                            authPaused = true
                            break
                        }
                        if (DownloadRateLimiter.isRateLimitCode(code)) {
                            val waitMs = rateLimiter.recordRateLimit(
                                errSource,
                                DownloadRateLimiter.extractRetryAfterMs(e),
                                attempt,
                            )
                            if (waitMs > DownloadRateLimiter.DEFAULT_MAX_INLINE_WAIT_MS) {
                                deferMs = waitMs
                                break
                            }
                            delay(waitMs)
                            continue
                        }
                        if (DownloadRateLimiter.isPermanentClientError(code, errSource)) {
                            break
                        }
                        Log.w(TAG, "批量子项下载失败 batchId=$batchId key=${item.artifactKey} attempt=$attempt", e)
                        if (attempt < MAX_ITEM_ATTEMPTS) {
                            delay(2_000L * attempt)
                        }
                    }
                }

                when {
                    safRevoked -> {
                        batchDao.updateItem(
                            item.copy(status = BatchDownloadItemEntity.STATUS_PENDING, updatedAt = System.currentTimeMillis()),
                        )
                        entryDao.deleteUnfinishedForBatchItem(
                            item.targetType, item.targetId, item.format, item.scopeKey, batchId,
                        )
                        batchDao.markBatchTerminalIfGeneration(
                            batchId, expectedGen, BatchDownloadEntity.STATUS_FAILED, BatchDownloadEntity.ERROR_SAF_REVOKED,
                        )
                        ItemFlow.StopWorker
                    }
                    authPaused -> {
                        batchDao.updateItem(
                            item.copy(status = BatchDownloadItemEntity.STATUS_PENDING, updatedAt = System.currentTimeMillis()),
                        )
                        entryDao.deleteUnfinishedForBatchItem(
                            item.targetType, item.targetId, item.format, item.scopeKey, batchId,
                        )
                        pauseForAuth(batchDao, entryDao, batchId, expectedGen)
                        ItemFlow.StopWorker
                    }
                    deferMs != null -> {
                        batchDao.updateItem(
                            item.copy(
                                status = BatchDownloadItemEntity.STATUS_PENDING,
                                attemptCount = attempt.coerceAtMost(MAX_ITEM_ATTEMPTS - 1),
                                updatedAt = System.currentTimeMillis(),
                            ),
                        )
                        entryDao.deleteUnfinishedForBatchItem(
                            item.targetType, item.targetId, item.format, item.scopeKey, batchId,
                        )
                        launcher?.scheduleContinuationIfGeneration(
                            batchId = batchId,
                            expectedGeneration = expectedGen,
                            unmeteredOnly = spec.unmeteredOnly,
                            delayMs = deferMs,
                            errorCode = BatchDownloadEntity.ERROR_RATE_LIMITED,
                        )
                        ItemFlow.StopWorker
                    }
                    succeeded -> {
                        batchDao.recordItemOutcomeIfGeneration(
                            batchId = batchId,
                            expectedGeneration = expectedGen,
                            item = item,
                            newStatus = BatchDownloadItemEntity.STATUS_DONE,
                            attemptCount = attempt,
                            lastError = null,
                        )
                        delay(if (item.targetType == "novel") NOVEL_ITEM_DELAY_MS else ILLUST_ITEM_DELAY_MS)
                        ItemFlow.NextItem
                    }
                    else -> {
                        // 显式将本批在途下载行标为 failed 并清 activeBatchId，避免残留 downloading 僵尸行
                        entryDao.markFailedForBatchItem(
                            item.targetType, item.targetId, item.format, item.scopeKey, batchId,
                        )
                        batchDao.recordItemOutcomeIfGeneration(
                            batchId = batchId,
                            expectedGeneration = expectedGen,
                            item = item,
                            newStatus = BatchDownloadItemEntity.STATUS_FAILED,
                            attemptCount = attempt,
                            lastError = lastErr,
                        )
                        ItemFlow.NextItem
                    }
                }
            }

            when (claimOutcome) {
                ClaimOutcome.Busy -> {
                    batchDao.recordItemOutcomeIfGeneration(
                        batchId = batchId,
                        expectedGeneration = expectedGen,
                        item = item,
                        newStatus = BatchDownloadItemEntity.STATUS_FAILED,
                        attemptCount = item.attemptCount + 1,
                        lastError = "ARTIFACT_BUSY",
                    )
                }
                is ClaimOutcome.Acquired -> {
                    if (claimOutcome.value == ItemFlow.StopWorker) return Result.success()
                }
            }
        }

        // ── 收尾终态 ───────────────────────────────────────────────────────────
        val finalBatch = batchDao.getBatch(batchId) ?: return Result.success()
        if (finalBatch.isTerminal || finalBatch.runGeneration != expectedGen) return Result.success()
        val failedCount = batchDao.countItemsByStatus(batchId, BatchDownloadItemEntity.STATUS_FAILED)
        val terminalStatus = if (failedCount > 0) {
            BatchDownloadEntity.STATUS_PARTIAL_FAILED
        } else {
            BatchDownloadEntity.STATUS_DONE
        }
        batchDao.markBatchTerminalIfGeneration(batchId, expectedGen, terminalStatus, null)
        return Result.success()
    }

    private enum class ItemFlow { NextItem, StopWorker }

    private suspend fun executeSingleItem(
        item: BatchDownloadItemEntity,
        batchId: Long,
        forceOverwrite: Boolean,
        refreshedPages: MutableSet<Int>,
        illustExecutor: com.pixiv.reader.core.network.illust.IllustWorkExecutor,
        novelExporter: com.pixiv.reader.feature.novel.data.NovelExporter,
    ) {
        when (item.targetType) {
            "illust" -> {
                val cached = UserWorksPaginator.decodeIllustMeta(item.metaJson)
                if (cached != null) {
                    illustExecutor.download(
                        illust = cached,
                        pageIndex = -1,
                        activeBatchId = batchId,
                        forceOverwrite = forceOverwrite,
                        expectedPageCount = item.expectedPageCount,
                        refreshedPages = refreshedPages,
                    )
                } else {
                    illustExecutor.downloadById(
                        illustId = item.targetId,
                        pageIndex = -1,
                        activeBatchId = batchId,
                        forceOverwrite = forceOverwrite,
                        expectedPageCount = item.expectedPageCount,
                        refreshedPages = refreshedPages,
                    )
                }
            }
            "novel" -> {
                val format = runCatching {
                    NovelExportFormat.valueOf(item.format.ifBlank { DownloadEntryEntity.FORMAT_EPUB })
                }.getOrDefault(NovelExportFormat.EPUB)
                novelExporter.exportResumable(
                    novelId = item.targetId,
                    format = format,
                    seriesId = null,
                    chapterIds = null,
                    activeBatchId = batchId,
                ).getOrThrow()
            }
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
            entryDao.deleteUnfinishedByBatch(batchId)
        }
    }

    private fun isOwnerAccountActive(currentUid: Long, ownerUid: Long): Boolean =
        currentUid > 0L && currentUid == ownerUid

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
        private const val MAX_SCAN_RETRIES = 3
        private const val MAX_SCAN_PAGES_PER_SEGMENT = 80
        private const val MAX_ITEM_ATTEMPTS = 3
        private const val MIN_FREE_DISK_BYTES = 100L * 1024L * 1024L
    }
}
