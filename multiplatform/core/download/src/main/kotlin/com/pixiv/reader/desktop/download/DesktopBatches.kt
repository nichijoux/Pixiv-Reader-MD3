package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.common.model.collectBatchPage
import com.pixiv.reader.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class BatchResult { SAVED, SKIPPED, FAILED }

/** 任务归属账号会话，窗口内切换页面不会中断。重启仅执行完整目录中尚未确认的作品。 */
internal class DesktopBatches(
    private val uid: Long,
    private val store: QueueStore,
    private val scope: CoroutineScope,
    private val current: () -> Boolean,
    private val unmetered: suspend () -> Boolean,
    private val download: suspend (AuthorBatch, Work) -> BatchResult,
    private val fetch: suspend (Query, String?) -> Page<Work>,
) {
    private val mutex = Mutex()
    private val running = mutableMapOf<Long, Job>()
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
        require(uid > 0 && user.id > 0 && options.maxPerCategory in 1..100)
        require(options.includeIllust || options.includeManga || options.includeNovel)
        require(!options.includeNovel || options.novelFormat in setOf("TXT", "EPUB", "PDF", "MARKDOWN", "DOCX"))
        if (busy(user.id)) return@withLock
        val id = maxOf(System.currentTimeMillis(), (records.keys.maxOrNull() ?: 0L) + 1)
        val progress = BatchProgress(id, user.id, user.name.orEmpty().ifBlank { user.id.toString() },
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
        if (batch.progress.status !in setOf(BatchStage.FAILED, BatchStage.PARTIAL_FAILED)) return@withLock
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
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val worker = coroutineContext.job
            var batch = initial
            suspend fun commit(next: AuthorBatch) = mutex.withLock {
                ensureActive()
                save(next)
                // 终态与释放重试资格必须在同一把锁下，避免点击刚出现的重试按钮时丢失请求。
                if (!next.progress.isActive && running[id] === worker) running.remove(id)
                batch = next
            }
            suspend fun stage(value: BatchStage, count: Int = batch.progress.discoveredCount, title: String? = null) {
                val next = batch.progress.copy(status = value, discoveredCount = count, currentItemTitle = title)
                if (batch.progress != next) commit(batch.copy(progress = next))
            }
            suspend fun awaitNetwork() {
                while (batch.options.unmeteredOnly && !unmetered()) {
                    stage(BatchStage.WAITING_NETWORK)
                    delay(5_000)
                }
                ensureActive()
                if (!current()) throw CancellationException("Session changed")
            }
            try {
                if (!batch.scanned) {
                    val items = scan(batch) { count ->
                        awaitNetwork()
                        stage(BatchStage.SCANNING, count)
                    }
                    commit(batch.copy(scanned = true, remaining = items,
                        progress = batch.progress.copy(discoveredCount = items.size)))
                }
                while (batch.remaining.isNotEmpty()) {
                    awaitNetwork()
                    val work = batch.remaining.first()
                    stage(BatchStage.RUNNING, title = work.title)
                    val result = download(batch, work)
                    val progress = batch.progress
                    commit(batch.copy(
                        remaining = batch.remaining.drop(1),
                        failed = if (result == BatchResult.FAILED) batch.failed + work else batch.failed,
                        progress = when (result) {
                            BatchResult.SAVED -> progress.copy(completedCount = progress.completedCount + 1)
                            BatchResult.SKIPPED -> progress.copy(skippedCount = progress.skippedCount + 1)
                            BatchResult.FAILED -> progress.copy(failedCount = progress.failedCount + 1)
                        },
                    ))
                }
                stage(if (batch.failed.isEmpty()) BatchStage.DONE else BatchStage.PARTIAL_FAILED)
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                val issue = if (error is StalledPage) BatchIssue.SCAN_STALLED else null
                commit(batch.copy(progress = batch.progress.copy(
                    status = BatchStage.FAILED, currentItemTitle = null, lastErrorCode = issue,
                )))
            } finally {
                withContext(NonCancellable) {
                    mutex.withLock { if (running[id] === worker) running.remove(id) }
                }
            }
        }
        running[id] = job
        job.start()
    }

    private class StalledPage : Exception()

    private suspend fun scan(batch: AuthorBatch, beforePage: suspend (Int) -> Unit): List<Work> {
        val options = batch.options
        val id = batch.progress.targetUserId
        val queries = buildList {
            if (options.includeIllust) add(Query(Feed.USER_WORKS, id = id, contentType = "illust"))
            if (options.includeManga) add(Query(Feed.USER_WORKS, id = id, contentType = "manga"))
            if (options.includeNovel) add(Query(Feed.USER_NOVELS, id = id))
        }
        val seen = mutableSetOf<String>()
        val items = mutableListOf<Work>()
        for (query in queries) {
            val visited = mutableSetOf<String>()
            var cursor: String? = null
            var count = 0
            do {
                beforePage(items.size)
                val page = fetch(query, cursor)
                val result = collectBatchPage(options.maxPerCategory, count, cursor, page.cursor, visited, page.items) { work ->
                    val type = if (query.feed == Feed.USER_NOVELS) work.isNovel else work.isImage && work.kind != Kind.UGOIRA
                    work.takeIf { type && it.id > 0 && it.creator.id == id && !it.muted &&
                        (!options.excludeR18 || !it.adult) && seen.add(it.blockKey) }
                }
                if (result.stalled) throw StalledPage()
                items += result.items
                count = result.collected
                cursor = result.nextUrl
                if (cursor != null) visited.add(cursor)
            } while (cursor != null)
        }
        return items
    }
}
