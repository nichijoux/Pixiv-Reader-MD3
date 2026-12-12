package com.pixiv.reader.app

import com.pixiv.reader.app.download.DownloadNotificationManager
import com.pixiv.reader.app.download.DownloadNotificationSink
import com.pixiv.reader.app.download.DownloadProgressState
import com.pixiv.reader.app.download.DownloadTaskKey
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadStatusRow
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 全局下载通知协调器：按 `events.subscriptionCount` 自动分流前后台终态提醒避免双响；
 * 首次快照仅建对比基线防止冷启动重复提示；进度更新经 500ms 节流与尾随刷新防系统丢弃通知。
 */
@Singleton
class DownloadCompletionNotifier internal constructor(
    private val downloadEntryDao: DownloadEntryDao,
    private val notificationSink: DownloadNotificationSink,
    private val batchDownloadDao: BatchDownloadDao? = null,
    private val throttleMs: Long = DEFAULT_THROTTLE_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {

    @Inject
    constructor(
        downloadEntryDao: DownloadEntryDao,
        batchDownloadDao: BatchDownloadDao,
        notificationManager: DownloadNotificationManager,
    ) : this(
        downloadEntryDao = downloadEntryDao,
        notificationSink = notificationManager,
        batchDownloadDao = batchDownloadDao,
        throttleMs = DEFAULT_THROTTLE_MS,
        nowMs = System::currentTimeMillis,
    )

    private val started = AtomicBoolean(false)
    private val mutex = Mutex()
    private var notifierScope: CoroutineScope? = null
    private var trailingFlushJob: Job? = null

    private var initialized = false
    private var previousRows: Map<DownloadTaskKey, DownloadStatusRow> = emptyMap()
    private var lastShownState: DownloadProgressState? = null
    private var lastShownAtMs: Long = 0L

    private var regularActive = false
    private var batchActive = false
    private var batchInitialized = false
    private var activeBatchSnapshots: Map<Long, BatchDownloadEntity> = emptyMap()

    private val _events = MutableSharedFlow<UiMessage>(extraBufferCapacity = 16)
    val events: SharedFlow<UiMessage> = _events.asSharedFlow()

    private val _hasActiveDownloads = MutableStateFlow(false)
    val hasActiveDownloads: StateFlow<Boolean> = _hasActiveDownloads.asStateFlow()

    fun start(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return
        notifierScope = scope
        notificationSink.ensureChannels()
        scope.launch {
            downloadEntryDao.observeAllStatuses().collect { rows ->
                handleSnapshot(rows, scope)
            }
        }
        batchDownloadDao?.let { dao ->
            scope.launch {
                dao.observeAllBatches().collect { batches ->
                    handleBatchSnapshot(batches, dao)
                }
            }
        }
    }

    /** 刚授予 POST_NOTIFICATIONS 权限后补发当前活跃进度，使通知立即上栏。 */
    fun refreshNotification() {
        val scope = notifierScope ?: return
        scope.launch {
            mutex.withLock {
                lastShownState?.let { notificationSink.showProgress(it) }
                activeBatchSnapshots.values.forEach { notificationSink.showBatchProgress(it) }
            }
        }
    }

    internal suspend fun handleSnapshot(
        rows: List<DownloadStatusRow>,
        scope: CoroutineScope? = null,
    ) {
        mutex.withLock {
            // 仅处理普通单作品任务；在途批次条目（activeBatchId != null）走独立批次通道防混叠与刷屏
            val regularRows = rows.filter { it.activeBatchId == null }
            // 首快照仅建立终态对比基线，避免冷启动对历史已完成/失败条目重复提醒
            if (initialized) {
                regularRows.forEach { row ->
                    val key = DownloadTaskKey(row)
                    val before = previousRows[key]
                    if (before != null && !isTerminal(before.status) && isTerminal(row.status)) {
                        val isSuccess = row.status == DownloadEntryEntity.STATUS_DONE
                        // 取消重新导出或入队回滚时恢复的是旧文件，不应再次提醒下载成功。
                        if (isSuccess && row.publishedNovelPath != null &&
                            row.publishedNovelPath == before.publishedNovelPath
                        ) return@forEach
                        if (_events.subscriptionCount.value > 0) {
                            _events.tryEmit(
                                UiMessage(
                                    if (isSuccess) R.string.download_complete else R.string.download_failed,
                                    listOf(row.title.orEmpty()),
                                    type = if (isSuccess) MessageType.SUCCESS else MessageType.ERROR,
                                ),
                            )
                        } else {
                            notificationSink.showResult(key, row.title.orEmpty(), isSuccess)
                        }
                    }
                }
            }
            initialized = true
            previousRows = regularRows.associateBy { DownloadTaskKey(it) }

            val activeState = buildProgressState(regularRows)
            trailingFlushJob?.cancel()
            trailingFlushJob = null
            regularActive = activeState != null
            _hasActiveDownloads.value = regularActive || batchActive
            if (activeState == null) {
                if (lastShownState != null) {
                    lastShownState = null
                    notificationSink.cancelProgress()
                }
                return@withLock
            }

            val prevShown = lastShownState
            if (prevShown == activeState) return@withLock

            val now = nowMs()
            // 任务数/形态/主标题变更、满百收敛或超出节流间隔时立即刷新，防止频繁 notify 被系统丢弃
            val shouldEmitImmediately = prevShown == null ||
                activeState.activeCount != prevShown.activeCount ||
                activeState.indeterminate != prevShown.indeterminate ||
                activeState.primaryTitle != prevShown.primaryTitle ||
                (activeState.progress == 100 && prevShown.progress != 100) ||
                (now - lastShownAtMs >= throttleMs)

            if (shouldEmitImmediately) {
                lastShownState = activeState
                lastShownAtMs = now
                notificationSink.showProgress(activeState)
            } else if (scope != null) {
                // 节流窗口内的纯进度变更调度一次尾随刷新，确保最终进度得以展现
                trailingFlushJob = scope.launch {
                    delay(throttleMs)
                    mutex.withLock {
                        if (!isActive) return@withLock
                        trailingFlushJob = null
                        val currentShown = lastShownState ?: return@withLock
                        if (activeState != currentShown) {
                            lastShownState = activeState
                            lastShownAtMs = nowMs()
                            notificationSink.showProgress(activeState)
                        }
                    }
                }
            }
        }
    }

    private fun buildProgressState(rows: List<DownloadStatusRow>): DownloadProgressState? {
        var activeCount = 0
        var downloadingCount = 0
        var totalProgress = 0L
        var primaryTitle = ""
        var firstActiveTitle = ""
        for (row in rows) {
            val downloading = row.status == DownloadEntryEntity.STATUS_DOWNLOADING
            if (!downloading && row.status != DownloadEntryEntity.STATUS_PENDING) continue
            activeCount++
            if (downloading) {
                downloadingCount++
                totalProgress += row.progress.coerceIn(0, 100)
            }
            val title = row.title.orEmpty()
            if (title.isNotBlank()) {
                if (firstActiveTitle.isEmpty()) firstActiveTitle = title
                if (downloading && primaryTitle.isEmpty()) primaryTitle = title
            }
        }
        if (activeCount == 0) return null
        return DownloadProgressState(
            activeCount = activeCount,
            downloadingCount = downloadingCount,
            pendingCount = activeCount - downloadingCount,
            primaryTitle = primaryTitle.ifEmpty { firstActiveTitle },
            progress = (totalProgress / activeCount).toInt(),
            indeterminate = downloadingCount == 0,
        )
    }

    private fun isTerminal(status: String): Boolean =
        status == DownloadEntryEntity.STATUS_DONE || status == DownloadEntryEntity.STATUS_FAILED

    internal suspend fun handleBatchSnapshot(
        batches: List<BatchDownloadEntity>,
        dao: BatchDownloadDao,
    ) {
        mutex.withLock {
            val activeNow = batches.asSequence().filter {
                it.isActive && it.status != BatchDownloadEntity.STATUS_PAUSED_AUTH
            }.associateBy { it.id }

            // 已离开活跃态的批次撤销独立进度通知；冷启动首快照对近期非活跃批次也补撤一次防重启残留
            activeBatchSnapshots.keys.forEach { prevId ->
                if (prevId !in activeNow) {
                    notificationSink.cancelBatchProgress(prevId)
                }
            }
            if (!batchInitialized) {
                batches.asSequence().filter { it.id !in activeNow }.take(10).forEach { stale ->
                    notificationSink.cancelBatchProgress(stale.id)
                }
                batchInitialized = true
            }
            activeNow.values.forEach { batch ->
                val prev = activeBatchSnapshots[batch.id]
                if (prev == null ||
                    prev.status != batch.status ||
                    prev.discoveredCount != batch.discoveredCount ||
                    prev.processedCount != batch.processedCount
                ) {
                    notificationSink.showBatchProgress(batch)
                }
            }
            activeBatchSnapshots = activeNow
            batchActive = activeNow.isNotEmpty()
            _hasActiveDownloads.value = regularActive || batchActive

            // 按代次去重：先投递成功再写 notifiedGeneration，避免权限关闭或缓冲满时吞掉提醒；
            // 重试后 runGeneration 递增，新一轮终态可正常再次汇总提醒。
            batches.forEach { batch ->
                val needsSummary = batch.notifiedGeneration < batch.runGeneration && (
                    batch.status == BatchDownloadEntity.STATUS_DONE ||
                        batch.status == BatchDownloadEntity.STATUS_PARTIAL_FAILED ||
                        batch.status == BatchDownloadEntity.STATUS_FAILED ||
                        batch.status == BatchDownloadEntity.STATUS_PAUSED_AUTH
                    )
                if (!needsSummary) return@forEach

                val delivered = if (_events.subscriptionCount.value > 0) {
                    val (res, type) = when (batch.status) {
                        BatchDownloadEntity.STATUS_DONE ->
                            R.string.batch_summary_done to MessageType.SUCCESS
                        BatchDownloadEntity.STATUS_PARTIAL_FAILED ->
                            R.string.batch_summary_partial to MessageType.INFO
                        BatchDownloadEntity.STATUS_PAUSED_AUTH ->
                            R.string.batch_summary_paused_auth to MessageType.ERROR
                        else ->
                            R.string.batch_summary_failed to MessageType.ERROR
                    }
                    val args = when (batch.status) {
                        BatchDownloadEntity.STATUS_PAUSED_AUTH -> listOf(batch.targetUserName)
                        else -> listOf(
                            batch.targetUserName,
                            batch.completedCount,
                            batch.skippedCount,
                            batch.failedCount,
                        )
                    }
                    _events.tryEmit(UiMessage(res, args, type = type))
                } else {
                    notificationSink.showBatchResult(batch)
                }
                if (delivered) {
                    dao.markGenerationNotified(batch.id, batch.runGeneration)
                }
            }
        }
    }

    companion object {
        const val DEFAULT_THROTTLE_MS = 500L
    }
}
