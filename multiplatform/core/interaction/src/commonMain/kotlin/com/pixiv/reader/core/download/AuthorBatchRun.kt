package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.core.common.model.eligibleBatchItem
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchItemResult
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.common.model.collectBatchPage
import com.pixiv.reader.core.common.model.finishedBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

const val SCAN_COMPLETE = "done"

class ScanCursor(val phase: String, val url: String? = null, val collected: Int = 0)

class ScanPageOutcome<T>(
    val items: List<T>,
    val nextPhase: String,
    val nextUrl: String?,
    val nextCollectedInPhase: Int,
    val stalled: Boolean = false,
)

fun UserBatchOptions.firstPhase(): String = phases.firstOrNull() ?: SCAN_COMPLETE

private inline fun <T, R : Any> UserBatchOptions.scanPage(
    cursor: ScanCursor,
    items: List<T>,
    nextUrl: String?,
    visited: Set<String>,
    map: (T) -> R?,
): ScanPageOutcome<R> {
    val page = collectBatchPage(maxPerCategory, cursor.collected, cursor.url, nextUrl, visited, items, map)
    if (page.nextUrl != null) return ScanPageOutcome(page.items, cursor.phase, page.nextUrl, page.collected, page.stalled)
    val phases = phases
    val phase = phases.indexOf(cursor.phase)
    val next = if (phase < 0) null else phases.getOrNull(phase + 1)
    return ScanPageOutcome(page.items, next ?: SCAN_COMPLETE, null, 0)
}

fun Work.batchTarget(options: UserBatchOptions) =
    DownloadTarget(targetType, id, if (isNovel) options.novelFormat else "", "")

class AuthorScan(
    private val author: Long,
    val options: UserBatchOptions,
    private val seen: MutableSet<String> = mutableSetOf(),
) {
    fun query(cursor: ScanCursor) = when (cursor.phase) {
        "novel" -> Query(Feed.USER_NOVELS, id = author)
        "illust", "manga" -> Query(Feed.USER_WORKS, id = author, contentType = cursor.phase)
        else -> error("Invalid scan phase")
    }

    fun <T, R : Any> collect(
        cursor: ScanCursor,
        visited: Set<String>,
        rows: List<T>,
        next: String?,
        project: (T) -> Work,
        owner: (T) -> Long? = { project(it).creator.id },
        accept: (T, DownloadTarget) -> R,
    ): ScanPageOutcome<R> {
        // 本页投影或元数据序列化失败时，重试仍须能收集此前已读到的作品。
        val added = mutableSetOf<String>()
        val page = options.scanPage(cursor, rows, next, visited) { item ->
            val work = project(item)
            val allowed = if (cursor.phase == "novel") work.isNovel else work.isImage && work.kind != Kind.UGOIRA
            if (!eligibleBatchItem(work.id, owner(item), author, allowed, work.muted, work.adult, options.excludeR18)) {
                return@scanPage null
            }
            val target = work.batchTarget(options)
            val key = target.artifactKey
            if (key in seen || !added.add(key)) null else accept(item, target)
        }
        seen.addAll(added)
        return page
    }
}

// 持久化的一项可能已经发布，但批次还没来得及计数。只允许本批的凭据覆盖“强制重下”。
inline fun existingBatchItem(
    busy: Boolean,
    busyResult: BatchItemResult,
    sameBatch: Boolean,
    skipExisting: Boolean,
    complete: () -> Boolean,
): BatchItemResult? = when {
    busy -> busyResult
    (!sameBatch && !skipExisting) || !complete() -> null
    sameBatch -> BatchItemResult.SAVED
    else -> BatchItemResult.SKIPPED
}

class BatchStop(val stage: BatchStage, val issue: BatchIssue? = null, val delayMs: Long = 0)

class BatchRetry(val delayMs: Long = 0, val stop: BatchStop? = null, val permanent: Boolean = false)

// 桌面一次扫描完成后才保存目录，Room 每页提交游标。只有宿主确认后才能推进扫描或取下一项。
class AuthorBatchRun(
    private val current: suspend () -> Boolean,
    private val validGeneration: suspend () -> Boolean = { true },
    private val ready: suspend () -> Unit = {},
    private val budget: (pages: Int?) -> BatchStop? = { null },
    private val attempts: Int = 1,
    private val pageInterval: Long = 0,
    private val stop: suspend (BatchStop) -> Unit,
) {
    private suspend fun proceed(pages: Int?): Boolean {
        currentCoroutineContext().ensureActive()
        if (!validGeneration() || !current()) return false
        budget(pages)?.let {
            stop(it)
            return false
        }
        return true
    }

    suspend fun <T> scan(
        scanner: AuthorScan,
        start: ScanCursor = ScanCursor(scanner.options.firstPhase()),
        beforePage: suspend () -> Long = { 0L },
        read: suspend (Query, ScanCursor, Set<String>) -> ScanPageOutcome<T>,
        retry: suspend (Exception, Int) -> BatchRetry = { _, _ -> BatchRetry(permanent = true) },
        append: suspend (ScanPageOutcome<T>) -> Boolean,
    ): Boolean {
        var cursor = start
        val visited = mutableSetOf<String>()
        var pages = 0
        var errors = 0
        while (cursor.phase != SCAN_COMPLETE) {
            if (!proceed(pages)) return false
            ready()
            val wait = beforePage()
            if (wait > 0L) {
                stop(BatchStop(BatchStage.WAITING_RETRY, BatchIssue.RATE_LIMITED, wait))
                return false
            }
            if (!current()) return false
            cursor.url?.let(visited::add)
            val outcome = try {
                read(scanner.query(cursor), cursor, visited)
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                val decision = retry(error, ++errors)
                if (decision.stop != null || decision.permanent || errors >= attempts) {
                    stop(decision.stop ?: BatchStop(BatchStage.FAILED))
                    return false
                }
                delay(decision.delayMs)
                continue
            }
            currentCoroutineContext().ensureActive()
            if (!current() || !append(outcome)) return false
            if (outcome.stalled) {
                stop(BatchStop(BatchStage.FAILED, BatchIssue.SCAN_STALLED))
                return false
            }
            errors = 0
            pages++
            if (cursor.phase != outcome.nextPhase) visited.clear()
            cursor = ScanCursor(outcome.nextPhase, outcome.nextUrl, outcome.nextCollectedInPhase)
            if (cursor.phase != SCAN_COMPLETE) delay(pageInterval)
        }
        return true
    }

    // 重试期间始终由原认领者持锁。中断不消耗剩余次数，长冷却给续跑至少保留一次机会。
    suspend fun item(
        previous: Int = 0,
        execute: suspend (attempt: Int) -> BatchItemResult?,
        retry: suspend (Exception, Int) -> BatchRetry = { error, _ -> throw error },
        pause: suspend (BatchStop, Int) -> Unit = { _, _ -> },
        record: suspend (BatchItemResult, Int, String?) -> Unit,
    ): Boolean {
        var attempt = previous
        var message: String? = null
        while (attempt < attempts) {
            currentCoroutineContext().ensureActive()
            if (!current() || (attempt > previous && !validGeneration())) return false
            attempt++
            val result = try {
                execute(attempt)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!validGeneration() || !current()) return false
                val decision = retry(error, attempt)
                message = error.message ?: error.toString()
                decision.stop?.let { reason ->
                    val count = if (reason.stage == BatchStage.WAITING_RETRY) attempt.coerceAtMost(attempts - 1) else previous
                    pause(reason, count)
                    stop(reason)
                    return false
                }
                if (decision.permanent) break
                if (attempt < attempts) delay(decision.delayMs)
                continue
            }
            if (result == null) {
                val reason = BatchStop(BatchStage.PAUSED_AUTH)
                pause(reason, previous)
                stop(reason)
                return false
            }
            currentCoroutineContext().ensureActive()
            if (!current()) return false
            record(result, attempt, null)
            return true
        }
        if (!current()) return false
        record(BatchItemResult.FAILED, attempt, message)
        return true
    }

    suspend fun <I : Any> download(
        next: suspend () -> I?,
        failures: suspend () -> Int,
        process: suspend (I) -> Boolean,
    ) {
        while (proceed(null)) {
            val item = next()
            if (item == null) {
                if (validGeneration() && current()) stop(BatchStop(finishedBatch(failures())))
                return
            }
            ready()
            if (!process(item)) return
        }
    }
}
