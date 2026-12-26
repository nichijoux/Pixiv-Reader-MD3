package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.download.DownloadClaims
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.batchName
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.download.AuthorBatchRun
import com.pixiv.reader.core.download.ScanCursor
import com.pixiv.reader.core.download.firstPhase
import com.pixiv.reader.core.download.scanPage
import com.pixiv.reader.core.common.model.BatchCounts
import com.pixiv.reader.core.common.model.BatchItemResult
import com.pixiv.reader.core.common.model.canResume
import com.pixiv.reader.core.common.model.eligibleBatchItem
import com.pixiv.reader.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 任务归属账号会话，窗口内切换页面不会中断。重启仅执行完整目录中尚未确认的作品。 */
internal class DesktopBatches(
    private val uid: Long,
    private val store: QueueStore,
    private val scope: CoroutineScope,
    private val current: () -> Boolean,
    private val unmetered: suspend () -> Boolean,
    private val download: suspend (AuthorBatch, Work) -> BatchItemResult,
    private val fetch: suspend (Query, String?) -> Page<Work>,
) {
    private val mutex = Mutex()
    private val running = DownloadClaims<Long, Job>()
    private val records = mutableMapOf<Long, AuthorBatch>()
    private val cards = MutableStateFlow<List<BatchProgress>>(emptyList())
    val progress = cards.asStateFlow()

    suspend fun restore() = mutex.withLock {
        check(records.isEmpty())
        store.batches().filter { it.owner == uid }.forEach { batch ->
            records[batch.progress.id] = batch
            if (batch.progress.isActive) launch(batch)
        }
        publish()
    }

    suspend fun start(user: AuthorInfo, options: UserBatchOptions) = mutex.withLock {
        require(uid > 0 && user.id > 0 && options.validSelection)
        if (busy(user.id)) return@withLock
        val id = maxOf(System.currentTimeMillis(), (records.keys.maxOrNull() ?: 0L) + 1)
        val progress = BatchProgress(id, user.id, user.batchName,
            user.avatar, options.unmeteredOnly)
        val batch = AuthorBatch(uid, options, progress)
        save(batch)
        launch(batch)
    }

    private fun busy(user: Long) = records.values.any { it.progress.targetUserId == user && it.progress.isActive }

    suspend fun cancel(id: Long) {
        val job = mutex.withLock { running[id] } ?: return
        job.cancelAndJoin()
        mutex.withLock {
            val batch = records[id] ?: return@withLock
            if (batch.progress.isActive && running[id] == null) {
                save(batch.copy(progress = batch.progress.copy(status = BatchStage.CANCELLED, currentItemTitle = null),
                    remaining = emptyList(), failed = emptyList()))
            }
        }
    }

    suspend fun retry(id: Long) = mutex.withLock {
        val batch = records[id] ?: return@withLock
        if (busy(batch.progress.targetUserId) || id in running) return@withLock
        if (!batch.progress.status.canResume()) return@withLock
        val next = batch.copy(
            remaining = batch.remaining + batch.failed, failed = emptyList(),
            progress = batch.progress.copy(status = BatchStage.QUEUED, failedCount = 0, lastErrorCode = null),
        )
        save(next)
        launch(next)
    }

    suspend fun dismiss(id: Long) = mutex.withLock {
        if (!current() || !scope.isActive) throw CancellationException("Session changed")
        if (records[id]?.progress?.isActive != false) return@withLock
        store.removeBatch(id)
        records.remove(id)
        publish()
    }

    private fun publish() {
        cards.value = records.values.map { it.progress }.sortedByDescending { it.id }
    }

    private suspend fun save(batch: AuthorBatch) {
        if (!current() || !scope.isActive) throw CancellationException("Session changed")
        store.putBatch(batch)
        records[batch.progress.id] = batch
        publish()
    }

    private fun launch(initial: AuthorBatch) {
        val id = initial.progress.id
        val job = scope.launch(start = CoroutineStart.LAZY) worker@{
            val worker = coroutineContext.job
            var batch = initial
            suspend fun commit(next: AuthorBatch) = mutex.withLock {
                ensureActive()
                save(next)
                // 终态与释放重试资格必须在同一把锁下，避免点击刚出现的重试按钮时丢失请求。
                if (!next.progress.isActive) running.release(id, worker)
                batch = next
            }
            suspend fun stage(value: BatchStage, count: Int = batch.progress.discoveredCount, title: String? = null) {
                val next = batch.progress.copy(status = value, discoveredCount = count, currentItemTitle = title)
                if (batch.progress != next) commit(batch.copy(progress = next))
            }
            suspend fun awaitNetwork() {
                while (batch.options.initialStage(online = true) { unmetered() } == BatchStage.WAITING_NETWORK) {
                    stage(BatchStage.WAITING_NETWORK)
                    delay(5_000)
                }
                ensureActive()
                if (!current()) throw CancellationException("Session changed")
            }
            val run = AuthorBatchRun(
                current = current,
                ready = ::awaitNetwork,
                stop = { end ->
                    commit(batch.copy(progress = batch.progress.copy(
                        status = end.stage, currentItemTitle = null, lastErrorCode = end.issue,
                    )))
                },
            )
            try {
                if (!batch.scanned) {
                    val items = mutableListOf<Work>()
                    val seen = mutableSetOf<String>()
                    val options = batch.options
                    val author = batch.progress.targetUserId
                    val scanned = run.scan(
                        start = ScanCursor(options.firstPhase()),
                        read = { cursor, visited ->
                            stage(BatchStage.SCANNING, items.size)
                            val novel = cursor.phase == "novel"
                            val query = if (novel) Query(Feed.USER_NOVELS, id = author)
                                else Query(Feed.USER_WORKS, id = author, contentType = cursor.phase)
                            val page = fetch(query, cursor.url)
                            options.scanPage(cursor, page.items, page.cursor, visited) { work ->
                                val allowed = if (novel) work.isNovel else work.isImage && work.kind != Kind.UGOIRA
                                work.takeIf {
                                    eligibleBatchItem(it.id, it.creator.id, author, allowed, it.muted, it.adult, options.excludeR18) &&
                                        seen.add(it.blockKey)
                                }
                            }
                        },
                        append = { page ->
                            items.addAll(page.items)
                            true
                        },
                    )
                    if (!scanned) return@worker
                    commit(batch.copy(scanned = true, remaining = items,
                        progress = batch.progress.copy(discoveredCount = items.size)))
                }
                run.download(
                    next = { batch.remaining.firstOrNull() },
                    failures = { batch.progress.failedCount },
                ) { work ->
                    stage(BatchStage.RUNNING, title = work.title)
                    run.item(execute = { download(batch, work) }) { result, _, _ ->
                        val progress = batch.progress
                        val counts = BatchCounts(progress.completedCount, progress.skippedCount, progress.failedCount)
                            .record(result.status)
                        commit(batch.copy(
                            remaining = batch.remaining.drop(1),
                            failed = if (result == BatchItemResult.FAILED) batch.failed + work else batch.failed,
                            progress = progress.copy(
                                completedCount = counts.completed, skippedCount = counts.skipped, failedCount = counts.failed,
                            ),
                        ))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                stage(BatchStage.FAILED)
            } finally {
                withContext(NonCancellable) {
                    mutex.withLock { running.release(id, worker) }
                }
            }
        }
        check(running.claim(id, job))
        job.start()
    }
}
