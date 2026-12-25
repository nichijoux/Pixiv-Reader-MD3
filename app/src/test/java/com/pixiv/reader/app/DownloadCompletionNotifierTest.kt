package com.pixiv.reader.app

import com.pixiv.reader.app.download.DownloadNotificationSink
import com.pixiv.reader.app.download.DownloadProgressState
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadStatusRow
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.dao.DownloadWithProgress
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadCompletionNotifierTest {

    private fun row(
        id: Long,
        status: String,
        title: String = "t$id",
        format: String = "",
        scopeKey: String = "",
        targetType: String = "illust",
        progress: Int = 0,
        activeBatchId: Long? = null,
    ) = DownloadStatusRow(
        targetType = targetType,
        targetId = id,
        format = format,
        status = status,
        title = title,
        scopeKey = scopeKey,
        progress = progress,
        activeBatchId = activeBatchId,
    )

    private class FakeDao(private val snapshotsFlow: Flow<List<DownloadStatusRow>>) : DownloadEntryDao {
        constructor(snapshots: List<List<DownloadStatusRow>>) : this(flowOf(*snapshots.toTypedArray()))

        private var latest = emptyList<DownloadStatusRow>()
        override suspend fun fileRefs() = error("unused")
        override suspend fun fileRefs(type: String, id: Long) = error("unused")
        override suspend fun batchEntries(batchId: Long) = error("unused")
        override suspend fun pauseBatchEntries(batchId: Long) = error("unused")
        override suspend fun activeStandaloneEntries(): List<DownloadEntryEntity> = error("unused")
        override fun observeActiveStatuses() = snapshotsFlow.map { rows ->
            latest = rows
            rows.filter { it.activeBatchId == null && it.status in listOf("pending", "downloading") }
        }
        override suspend fun terminalStatus(type: String, targetId: Long, format: String, scopeKey: String) =
            latest.singleOrNull {
                it.targetType == type && it.targetId == targetId && it.format == format && it.scopeKey == scopeKey &&
                    it.activeBatchId == null && it.status in listOf("done", "failed")
            }
        override fun observeStatus(
            targetType: String,
            targetId: Long,
            format: String,
            scopeKey: String,
        ): Flow<String?> = throw UnsupportedOperationException()
        override suspend fun orphanBatchIds(): List<Long> = emptyList()
        override suspend fun detachCompleted(batchId: Long) = Unit
        override suspend fun getWithProgress(type: String, targetId: Long, format: String, scopeKey: String): DownloadWithProgress? =
            throw UnsupportedOperationException()
        override suspend fun upsert(entity: DownloadEntryEntity) = throw UnsupportedOperationException()
        override suspend fun updateProgress(
            type: String,
            targetId: Long,
            format: String,
            progress: Int,
            scopeKey: String,
            activeBatchId: Long?,
        ) = throw UnsupportedOperationException()
        override suspend fun delete(entity: DownloadEntryEntity) = throw UnsupportedOperationException()
        override suspend fun deleteIfUnowned(type: String, targetId: Long, format: String, scopeKey: String): Int =
            throw UnsupportedOperationException()
        override suspend fun restorePublishedNovels(batchId: Long, novelId: Long?, format: String?, scopeKey: String?) =
            throw UnsupportedOperationException()
        override suspend fun deleteUnfinishedByBatch(batchId: Long) = throw UnsupportedOperationException()
        override suspend fun deleteUnfinishedForBatchItem(
            type: String,
            targetId: Long,
            format: String,
            scopeKey: String,
            batchId: Long,
        ): Int = throw UnsupportedOperationException()
        override suspend fun clearInactiveProgress() = error("unused")
    }

    private class FakeBatchDao(
        private val batchesFlow: Flow<List<BatchDownloadEntity>>,
    ) : BatchDownloadDao {
        val notifiedGenerations = mutableMapOf<Long, Int>()

        override fun observeVisibleBatchesForAccount(ownerAccountId: Long): Flow<List<BatchDownloadEntity>> = batchesFlow
        override fun observeNotificationBatches(): Flow<List<BatchDownloadEntity>> = batchesFlow
        override fun observeActiveByLockKey(lockKey: String): Flow<BatchDownloadEntity?> = throw UnsupportedOperationException()
        override suspend fun getBatch(id: Long): BatchDownloadEntity? = null
        override suspend fun getActiveBatches(): List<BatchDownloadEntity> = emptyList()
        override suspend fun getActiveBatchesForAccount(ownerAccountId: Long): List<BatchDownloadEntity> = emptyList()
        override suspend fun getActiveByLockKey(lockKey: String): BatchDownloadEntity? = null
        override suspend fun insertBatchIgnore(entity: BatchDownloadEntity): Long = 1L
        override suspend fun savePublishedEntry(entry: DownloadEntryEntity) = error("通知不能提交文件")
        override suspend fun updateBatch(entity: BatchDownloadEntity) = Unit
        override suspend fun updateWorkIdIfGeneration(
            batchId: Long,
            expectedGeneration: Int,
            workId: String?,
            updatedAt: Long,
        ): Int = 1
        override suspend fun markGenerationNotified(batchId: Long, generation: Int): Int {
            val prev = notifiedGenerations[batchId] ?: -1
            if (prev >= generation) return 0
            notifiedGenerations[batchId] = generation
            return 1
        }
        override suspend fun dismissBatchForAccount(batchId: Long, ownerAccountId: Long, updatedAt: Long) = Unit
        override suspend fun deleteBatch(batchId: Long) = Unit
        override suspend fun insertItemsIgnore(items: List<BatchDownloadItemEntity>): List<Long> = emptyList()
        override suspend fun artifactKeys(batchId: Long): List<String> = emptyList()
        override suspend fun getNextPendingItem(batchId: Long): BatchDownloadItemEntity? = null
        override suspend fun countItems(batchId: Long): Int = 0
        override suspend fun countItemsByStatus(batchId: Long, status: String): Int = 0
        override suspend fun maxOrderIndex(batchId: Long): Int? = null
        override suspend fun updateUnfinishedItem(
            batchId: Long, itemId: Long, status: String, attemptCount: Int, lastError: String?, now: Long,
        ): Int = error("unused")
        override suspend fun resetRunningItemsToPending(batchId: Long, updatedAt: Long): Int = 0
        override suspend fun markUnfinishedItemsCancelled(batchId: Long, updatedAt: Long): Int = 0
        override suspend fun resetFailedItemsToPending(batchId: Long, updatedAt: Long): Int = 0
    }

    private class FakeSink(
        var allowBatchResultDelivery: Boolean = true,
    ) : DownloadNotificationSink {
        data class ResultCall(val key: DownloadTaskKey, val title: String, val isSuccess: Boolean)

        var channelsEnsured = 0
        val shownProgress = mutableListOf<DownloadProgressState>()
        var cancelCount = 0
        val results = mutableListOf<ResultCall>()
        val batchProgress = mutableListOf<BatchDownloadEntity>()
        val batchCancelled = mutableListOf<Long>()
        val batchResults = mutableListOf<BatchDownloadEntity>()

        override fun ensureChannels() {
            channelsEnsured++
        }

        override fun showProgress(state: DownloadProgressState) {
            shownProgress += state
        }

        override fun cancelProgress() {
            cancelCount++
        }

        override fun showResult(key: DownloadTaskKey, title: String, isSuccess: Boolean) {
            results += ResultCall(key, title, isSuccess)
        }

        override fun showBatchProgress(batch: BatchDownloadEntity) {
            batchProgress += batch
        }

        override fun cancelBatchProgress(batchId: Long) {
            batchCancelled += batchId
        }

        override fun showBatchResult(batch: BatchDownloadEntity): Boolean {
            if (!allowBatchResultDelivery) return false
            batchResults += batch
            return true
        }
    }

    private fun collectForegroundEvents(
        snapshots: List<List<DownloadStatusRow>>,
        sink: FakeSink = FakeSink(),
    ): List<UiMessage> {
        val events = mutableListOf<UiMessage>()
        runTest {
            val notifier = DownloadCompletionNotifier(
                downloadEntryDao = FakeDao(snapshots),
                notificationSink = sink,
                nowMs = { testScheduler.currentTime },
            )
            // 先让 events 订阅运行到挂起点，确保前台 subscriptionCount > 0
            val job = launch { notifier.events.collect { events += it } }
            runCurrent()
            notifier.start(backgroundScope)
            runCurrent()
            job.cancel()
        }
        return events
    }

    @Test
    fun `downloading 到 done 迁移发完成通知且前台不重发系统结果`() = runTest {
        val sink = FakeSink()
        val events = collectForegroundEvents(
            listOf(
                listOf(row(1, "downloading")),
                listOf(row(1, "done")),
            ),
            sink = sink,
        )
        assertEquals(1, events.size)
        assertEquals(MessageType.SUCCESS, events[0].type)
        assertTrue(events[0].args.contains("t1"))
        assertTrue(sink.results.isEmpty())
    }

    @Test
    fun `三项并发进度只在离开队列时通知一次并忽略取消和转入批次`() {
        val active = (1L..3L).map { row(it, "downloading") }
        val events = collectForegroundEvents(
            buildList {
                for (step in 1..30) add(active.map { it.copy(progress = step) })
                add(listOf(row(1, "done"), row(2, "failed"), row(3, "downloading", activeBatchId = 42)))
                add(listOf(row(1, "done"), row(2, "failed"), row(3, "done")))
                add(listOf(row(4, "pending")))
                add(emptyList())
            },
        )
        assertEquals(listOf(MessageType.SUCCESS, MessageType.ERROR), events.map { it.type })
        assertEquals(listOf("t1", "t2"), events.map { it.args.single() })
    }

    @Test
    fun `取消重新导出恢复旧路径不提醒而发布新文件仍提醒`() = runTest {
        val pending = row(4, "pending", format = "TXT", targetType = "novel")
            .copy(publishedNovelPath = "content://media/old")
        val restored = pending.copy(status = "done")
        val published = restored.copy(publishedNovelPath = "content://media/new")
        val events = collectForegroundEvents(
            listOf(pending, restored, pending, published).map { listOf(it) },
            sink = FakeSink(),
        )
        assertEquals(1, events.size)
        assertEquals(MessageType.SUCCESS, events.single().type)
    }

    @Test
    fun `downloading 到 failed 迁移发失败通知`() = runTest {
        val events = collectForegroundEvents(
            listOf(
                listOf(row(2, "downloading")),
                listOf(row(2, "failed")),
            ),
        )
        assertEquals(1, events.size)
        assertEquals(MessageType.ERROR, events[0].type)
    }

    @Test
    fun `首快照即终态的历史条目不通知也不展示进度`() = runTest {
        val sink = FakeSink()
        val events = collectForegroundEvents(
            listOf(
                listOf(row(3, "done", progress = 100), row(4, "failed", progress = 30)),
                listOf(row(3, "done", progress = 100), row(4, "failed", progress = 30)),
            ),
            sink = sink,
        )
        assertTrue(events.isEmpty())
        assertTrue(sink.shownProgress.isEmpty())
        assertTrue(sink.results.isEmpty())
        assertEquals(0, sink.cancelCount)
    }

    @Test
    fun `downloading 中途快照不发终态通知`() = runTest {
        val sink = FakeSink()
        val events = collectForegroundEvents(
            listOf(
                listOf(row(4, "downloading", progress = 10)),
                listOf(row(4, "downloading", progress = 60)),
            ),
            sink = sink,
        )
        assertTrue(events.isEmpty())
        assertTrue(sink.results.isEmpty())
    }

    @Test
    fun `pending 到 done 通知且同作品多格式与作用域互不干扰`() = runTest {
        val events = collectForegroundEvents(
            listOf(
                listOf(
                    row(5, "pending", targetType = "novel", format = "TXT", scopeKey = ""),
                    row(5, "downloading", targetType = "novel", format = "EPUB", scopeKey = "series", progress = 50),
                ),
                listOf(
                    row(5, "done", targetType = "novel", format = "TXT", scopeKey = "", progress = 100),
                    row(5, "done", targetType = "novel", format = "EPUB", scopeKey = "series", progress = 100),
                ),
            ),
        )
        assertEquals(2, events.size)
    }

    @Test
    fun `后台无前台订阅时终态转为系统结果通知`() = runTest {
        val flow = MutableSharedFlow<List<DownloadStatusRow>>()
        val sink = FakeSink()
        val notifier = DownloadCompletionNotifier(
            downloadEntryDao = FakeDao(flow),
            notificationSink = sink,
            nowMs = { testScheduler.currentTime },
        )
        notifier.start(backgroundScope)
        runCurrent()

        assertEquals(1, sink.channelsEnsured)
        flow.emit(listOf(row(10, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 20, title = "BgWork")))
        assertTrue(notifier.hasActiveDownloads.value)

        flow.emit(listOf(row(10, DownloadEntryEntity.STATUS_DONE, progress = 100, title = "BgWork")))
        assertFalse(notifier.hasActiveDownloads.value)
        assertEquals(1, sink.cancelCount)
        assertEquals(1, sink.results.size)
        assertEquals("BgWork", sink.results[0].title)
        assertTrue(sink.results[0].isSuccess)
    }

    @Test
    fun `进度按节流窗口更新并在窗口结束后尾随刷新`() = runTest {
        val flow = MutableSharedFlow<List<DownloadStatusRow>>()
        val sink = FakeSink()
        val notifier = DownloadCompletionNotifier(
            downloadEntryDao = FakeDao(flow),
            notificationSink = sink,
            throttleMs = 500L,
            nowMs = { testScheduler.currentTime },
        )
        notifier.start(backgroundScope)
        runCurrent()

        flow.emit(listOf(row(20, DownloadEntryEntity.STATUS_PENDING, progress = 0, title = "Art 20")))
        assertEquals(1, sink.shownProgress.size)
        assertTrue(sink.shownProgress[0].indeterminate)

        advanceTimeBy(50)
        flow.emit(listOf(row(20, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 10, title = "Art 20")))
        assertEquals(2, sink.shownProgress.size)
        assertEquals(10, sink.shownProgress[1].progress)
        assertFalse(sink.shownProgress[1].indeterminate)

        advanceTimeBy(150)
        flow.emit(listOf(row(20, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 35, title = "Art 20")))
        assertEquals(2, sink.shownProgress.size)

        advanceTimeBy(500)
        runCurrent()
        assertEquals(3, sink.shownProgress.size)
        assertEquals(35, sink.shownProgress[2].progress)

        advanceTimeBy(600)
        flow.emit(listOf(row(20, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 80, title = "Art 20")))
        assertEquals(4, sink.shownProgress.size)
        assertEquals(80, sink.shownProgress[3].progress)
    }

    @Test
    fun `进度恢复为已展示值后不再投递过期的尾随进度`() = runTest {
        val sink = FakeSink()
        val notifier = DownloadCompletionNotifier(
            downloadEntryDao = FakeDao(emptyList<List<DownloadStatusRow>>()),
            notificationSink = sink,
            nowMs = { testScheduler.currentTime },
        )
        notifier.handleSnapshot(listOf(row(20, "downloading", progress = 20)), backgroundScope)
        advanceTimeBy(100)
        notifier.handleSnapshot(listOf(row(20, "downloading", progress = 30)), backgroundScope)
        advanceTimeBy(100)
        notifier.handleSnapshot(listOf(row(20, "downloading", progress = 20)), backgroundScope)
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(listOf(20), sink.shownProgress.map { it.progress })
    }

    @Test
    fun `多任务聚合计算平均进度且单任务失败时其余任务继续显示`() = runTest {
        val flow = MutableSharedFlow<List<DownloadStatusRow>>()
        val sink = FakeSink()
        val notifier = DownloadCompletionNotifier(
            downloadEntryDao = FakeDao(flow),
            notificationSink = sink,
            throttleMs = 500L,
            nowMs = { testScheduler.currentTime },
        )
        notifier.start(backgroundScope)
        runCurrent()

        flow.emit(listOf(row(1, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 60, title = "First")))
        assertEquals(60, sink.shownProgress.last().progress)

        advanceTimeBy(100)
        flow.emit(
            listOf(
                row(1, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 60, title = "First"),
                row(2, DownloadEntryEntity.STATUS_PENDING, progress = 0, title = "Second"),
            ),
        )
        val combined = sink.shownProgress.last()
        assertEquals(2, combined.activeCount)
        assertEquals(1, combined.downloadingCount)
        assertEquals(1, combined.pendingCount)
        assertEquals(30, combined.progress)

        advanceTimeBy(50)
        flow.emit(
            listOf(
                row(1, DownloadEntryEntity.STATUS_FAILED, progress = 60, title = "First"),
                row(2, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 40, title = "Second"),
            ),
        )
        assertEquals(0, sink.cancelCount)
        assertEquals("Second", sink.shownProgress.last().primaryTitle)
        assertEquals(40, sink.shownProgress.last().progress)
        assertEquals(1, sink.results.size)
        assertFalse(sink.results[0].isSuccess)
    }

    @Test
    fun `任务取消删除后立即撤销通知且待刷新尾随任务不复活`() = runTest {
        val flow = MutableSharedFlow<List<DownloadStatusRow>>()
        val sink = FakeSink()
        val notifier = DownloadCompletionNotifier(
            downloadEntryDao = FakeDao(flow),
            notificationSink = sink,
            throttleMs = 500L,
            nowMs = { testScheduler.currentTime },
        )
        notifier.start(backgroundScope)
        runCurrent()

        flow.emit(listOf(row(30, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 20, title = "CancelArt")))
        advanceTimeBy(100)
        flow.emit(listOf(row(30, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 30, title = "CancelArt")))
        assertEquals(1, sink.shownProgress.size)

        advanceTimeBy(100)
        flow.emit(emptyList())
        assertEquals(1, sink.cancelCount)
        assertFalse(notifier.hasActiveDownloads.value)
        assertTrue(sink.results.isEmpty())

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, sink.shownProgress.size)
    }

    @Test
    fun `在途批次条目不混入普通进度也不触发逐条终态提醒`() = runTest {
        val sink = FakeSink()
        val events = collectForegroundEvents(
            listOf(
                listOf(row(99, DownloadEntryEntity.STATUS_DOWNLOADING, progress = 50, activeBatchId = 7L)),
                listOf(row(99, DownloadEntryEntity.STATUS_DONE, progress = 100, activeBatchId = null)),
            ),
            sink = sink,
        )
        assertTrue(events.isEmpty())
        assertTrue(sink.shownProgress.isEmpty())
        assertTrue(sink.results.isEmpty())
    }

    @Test
    fun `批次进入终态只发一条去重汇总并撤销独立进度通知`() = runTest {
        val entryFlow = MutableSharedFlow<List<DownloadStatusRow>>()
        val batchFlow = MutableSharedFlow<List<BatchDownloadEntity>>()
        val sink = FakeSink()
        val batchDao = FakeBatchDao(batchFlow)
        val notifier = DownloadCompletionNotifier(
            downloadEntryDao = FakeDao(entryFlow),
            notificationSink = sink,
            batchDownloadDao = batchDao,
            nowMs = { testScheduler.currentTime },
        )
        notifier.start(backgroundScope)
        runCurrent()

        val running = BatchDownloadEntity(
            id = 5L,
            ownerAccountId = 1L,
            targetUserId = 100L,
            targetUserName = "ArtistA",
            activeLockKey = "1:100",
            configJson = "{}",
            status = BatchDownloadEntity.STATUS_RUNNING,
            discoveredCount = 10,
            completedCount = 4,
        )
        batchFlow.emit(listOf(running))
        assertTrue(notifier.hasActiveDownloads.value)
        assertEquals(1, sink.batchProgress.size)

        val doneGen1 = running.copy(
            status = BatchDownloadEntity.STATUS_PARTIAL_FAILED,
            activeLockKey = null,
            completedCount = 8,
            failedCount = 2,
            runGeneration = 1,
            notifiedGeneration = -1,
        )
        batchFlow.emit(listOf(doneGen1))
        // 同代次重复快照（DB 已经落了 notifiedGeneration = 1）不再重发
        batchFlow.emit(listOf(doneGen1.copy(notifiedGeneration = 1)))

        assertFalse(notifier.hasActiveDownloads.value)
        assertEquals(listOf(5L), sink.batchCancelled)
        assertEquals(1, sink.batchResults.size)
        assertEquals(1, batchDao.notifiedGenerations[5L])

        // 重试推进到第 2 代并再次完成时，允许发送新一轮汇总提醒
        val doneGen2 = doneGen1.copy(
            status = BatchDownloadEntity.STATUS_DONE,
            completedCount = 10,
            failedCount = 0,
            runGeneration = 2,
            notifiedGeneration = 1,
        )
        batchFlow.emit(listOf(doneGen2))
        assertEquals(2, sink.batchResults.size)
        assertEquals(2, batchDao.notifiedGenerations[5L])
    }

    @Test
    fun `通知权限关闭导致投递失败时不提前消耗提醒代次且冷启动清理遗留终态进度`() = runTest {
        val entryFlow = MutableSharedFlow<List<DownloadStatusRow>>()
        val batchFlow = MutableSharedFlow<List<BatchDownloadEntity>>()
        val sink = FakeSink(allowBatchResultDelivery = false)
        val batchDao = FakeBatchDao(batchFlow)
        val notifier = DownloadCompletionNotifier(
            downloadEntryDao = FakeDao(entryFlow),
            notificationSink = sink,
            batchDownloadDao = batchDao,
            nowMs = { testScheduler.currentTime },
        )
        notifier.start(backgroundScope)
        runCurrent()

        val staleDone = BatchDownloadEntity(
            id = 9L,
            ownerAccountId = 1L,
            targetUserId = 200L,
            targetUserName = "ArtistB",
            activeLockKey = null,
            configJson = "{}",
            status = BatchDownloadEntity.STATUS_DONE,
            runGeneration = 1,
            notifiedGeneration = -1,
        )
        batchFlow.emit(listOf(staleDone))
        // 冷启动补撤残留进度通知，且因投递失败不消耗 notifiedGeneration
        assertEquals(listOf(9L), sink.batchCancelled)
        assertTrue(sink.batchResults.isEmpty())
        assertTrue(batchDao.notifiedGenerations.isEmpty())

        // 授予权限后再次收到快照可成功补发
        sink.allowBatchResultDelivery = true
        batchFlow.emit(listOf(staleDone))
        assertEquals(1, sink.batchResults.size)
        assertEquals(1, batchDao.notifiedGenerations[9L])
    }
}
