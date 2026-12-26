package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.canResume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// 同一宿主的启动、恢复、取消在调度锁内串行提交。数据库仍须原子检查活动锁和执行代次。
class BatchScheduler<T : Any>(
    private val account: () -> Long,
    private val owner: (T) -> Long,
    private val progress: (T) -> BatchProgress,
    private val activeId: suspend (owner: Long, author: Long) -> Long?,
    private val read: suspend (Long) -> T?,
    private val schedule: suspend (row: T, replace: Boolean) -> Unit,
) {
    suspend fun start(
        spec: BatchDownloadSpec,
        initial: BatchStage,
        create: suspend (Long, BatchProgress) -> T?,
        rollback: suspend (T, Exception) -> Unit,
    ): BatchStartResult {
        if (spec.targetUserId <= 0 || !spec.options.validSelection) return BatchStartResult.EmptySelection
        val uid = account()
        if (uid <= 0) return BatchStartResult.NotLoggedIn
        suspend fun existing() = activeId(uid, spec.targetUserId)?.let { BatchStartResult.AlreadyActive(it) }
        existing()?.let { return it }
        if (uid != account()) return BatchStartResult.NotLoggedIn
        val row = create(uid, spec.progress(0, initial))
            ?: return existing() ?: BatchStartResult.Failed("insert batch failed")
        val error = dispatch(row, replace = false, rollback)
        return if (error == null) BatchStartResult.Started(progress(row).id)
        else BatchStartResult.Failed(error.message.orEmpty())
    }

    suspend fun retry(
        id: Long,
        allowAuth: Boolean = false,
        prepare: suspend (T, BatchProgress) -> T?,
        rollback: suspend (before: T, submitted: T, failure: Exception) -> Unit,
    ): Boolean {
        val uid = account()
        if (uid <= 0) return false
        val before = read(id)?.takeIf { owner(it) == uid } ?: return false
        val state = progress(before)
        if (!state.status.canResume(allowAuth)) return false
        if (activeId(uid, state.targetUserId)?.let { it != id } == true || uid != account()) return false
        val next = prepare(before, state.copy(
            status = BatchStage.QUEUED, failedCount = 0, currentItemTitle = null, lastErrorCode = null,
        )) ?: return false
        return dispatch(next, replace = true) { row, error -> rollback(before, row, error) } == null
    }

    // 发出调度前必须持久化；一旦写入，取消调用方也要完成交接或回滚。
    private suspend fun dispatch(
        row: T,
        replace: Boolean,
        rollback: suspend (T, Exception) -> Unit,
    ): Exception? = withContext(NonCancellable) {
        try {
            check(owner(row) == account()) { "Session changed" }
            schedule(row, replace)
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            rollback(row, error)
            error
        }
    }

    suspend fun restore(
        id: Long,
        running: suspend (T) -> Boolean,
        pause: suspend (T) -> Unit = {},
        prepare: suspend (previous: T, current: T) -> Boolean = { _, _ -> true },
    ) {
        fun eligible(row: T) = progress(row).let { it.isActive && it.status != BatchStage.PAUSED_AUTH }
        val before = read(id)?.takeIf(::eligible) ?: return
        val uid = owner(before)
        if (uid <= 0 || uid != account()) return pause(before)
        if (running(before)) return
        // 查询系统任务期间可能有旧执行者完成。重读后再恢复，不复活已经结束的批次。
        val row = read(id)?.takeIf { owner(it) == uid && eligible(it) } ?: return
        currentCoroutineContext().ensureActive()
        if (uid != account()) return pause(row)
        if (!prepare(before, row)) return
        if (uid == account()) schedule(row, true) else pause(row)
    }
}
