package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.download.AuthorScan
import com.pixiv.reader.core.download.BatchScheduler
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.download.BatchStartResult
import com.pixiv.reader.core.download.DownloadClaims
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.download.AuthorBatchRun
import com.pixiv.reader.core.common.model.BatchCounts
import com.pixiv.reader.core.common.model.BatchItemResult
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
    private val running = DownloadClaims<Long, Job>(mutex)
    private val records = mutableMapOf<Long, AuthorBatch>()
    private val cards = MutableStateFlow<List<BatchProgress>>(emptyList())
    val progress = cards.asStateFlow()

    private val scheduler = BatchScheduler(
        account = { uid.takeIf { current() && scope.isActive } ?: 0L },
        owner = AuthorBatch::owner,
        progress = AuthorBatch::progress,
        activeId = { owner, author ->
            records.values.firstOrNull {
                it.owner == owner && it.progress.targetUserId == author && it.progress.isActive
            }?.progress?.id
        },
        read = { records[it] },
        schedule = { row, _ -> launch(row) },
    )

    suspend fun restore() = mutex.withLock {
        check(records.isEmpty())
        for (batch in store.batches().filter { it.owner == uid }) {
            val id = batch.progress.id
            records[id] = batch
            scheduler.restore(id, running = { id in running })
        }
        publish()
    }

    suspend fun start(user: AuthorInfo, options: UserBatchOptions) = mutex.withLock {
        val result = scheduler.start(
            BatchDownloadSpec(user, options), BatchStage.QUEUED,
            create = { owner, pending ->
                val id = maxOf(System.currentTimeMillis(), (records.keys.maxOrNull() ?: 0L) + 1)
                AuthorBatch(owner, options, pending.copy(id = id)).also { save(it) }
            },
            rollback = { row, _ ->
                store.removeBatch(row.progress.id)
                records.remove(row.progress.id)
                publish()
            },
        )
        when (result) {
            is BatchStartResult.Started, is BatchStartResult.AlreadyActive -> Unit
            is BatchStartResult.Failed -> error(result.reason)
            BatchStartResult.NotLoggedIn -> throw CancellationException("Session changed")
            BatchStartResult.EmptySelection -> throw IllegalArgumentException("Invalid selection")
        }
    }

    suspend fun cancel(id: Long) {
        val job = mutex.withLock { running[id] } ?: return
        job.cancelAndJoin()
        mutex.withLock {
            running.release(id, job)
            val batch = records[id] ?: return@withLock
            if (batch.progress.isActive && running[id] == null) {
                save(batch.copy(progress = batch.progress.copy(status = BatchStage.CANCELLED, currentItemTitle = null),
                    remaining = emptyList(), failed = emptyList()))
            }
        }
    }

    suspend fun retry(id: Long) = mutex.withLock<Unit> {
        scheduler.retry(
            id,
            prepare = { row, state ->
                if (id in running) null else row.copy(
                    remaining = row.remaining + row.failed, failed = emptyList(), progress = state,
                ).also { save(it) }
            },
            rollback = { before, _, _ -> save(before) },
        )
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

    private suspend fun save(batch: AuthorBatch, previous: AuthorBatch? = null) {
        if (!current() || !scope.isActive) throw CancellationException("Session changed")
        // 扫描完毕后目录固定，标题只在窗口内更新。重试、取消和全部完成时再整体替换。
        if (previous?.scanned != true || batch.progress.status == BatchStage.DONE) {
            store.putBatch(batch)
        } else if (batch.progress.status != BatchStage.RUNNING ||
            batch.progress.processedCount != previous.progress.processedCount) {
            store.checkpointBatch(batch, batch.progress.failedCount > previous.progress.failedCount)
        }
        records[batch.progress.id] = batch
        publish()
    }

    private fun launch(initial: AuthorBatch) {
        val id = initial.progress.id
        running.launchTask(scope, id) worker@{
            val worker = coroutineContext.job
            var batch = initial
            suspend fun commit(next: AuthorBatch) = mutex.withLock {
                ensureActive()
                save(next, batch)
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
                    val scanner = AuthorScan(batch.progress.targetUserId, batch.options)
                    val scanned = run.scan(
                        scanner,
                        read = { query, cursor, visited ->
                            stage(BatchStage.SCANNING, items.size)
                            val page = fetch(query, cursor.url)
                            scanner.collect(cursor, visited, page.items, page.cursor, { it }) { work, _ -> work }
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
                            remaining = if (batch.remaining.size == 1) emptyList() else batch.remaining.subList(1, batch.remaining.size),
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
            }
        }
    }
}
