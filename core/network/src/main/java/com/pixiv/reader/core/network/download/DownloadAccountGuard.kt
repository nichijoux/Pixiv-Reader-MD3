package com.pixiv.reader.core.network.download

import androidx.work.ListenableWorker.Result
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.session.SessionRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DownloadAccountGuard @Inject constructor(
    private val sessions: SessionRepository,
    private val dao: DownloadEntryDao,
) {
    // 在产物认领锁内执行，防止旧任务取消时误写新任务的状态。
    suspend fun run(
        tags: Set<String>,
        type: String,
        id: Long,
        format: String = "",
        scopeKey: String = "",
        block: suspend () -> Result,
    ): Result {
        val owner = DownloadQueue.owner(tags) ?: sessions.activeUid.value
        return whileAccountActive(sessions.activeUid, owner, block) ?: run {
            val entry = dao.get(type, id, format, scopeKey)
            if (entry != null && entry.activeBatchId == null &&
                entry.status in listOf(DownloadEntryEntity.STATUS_DOWNLOADING, DownloadEntryEntity.STATUS_PENDING)
            ) {
                dao.upsert(entry.copy(status = DownloadEntryEntity.STATUS_FAILED, updatedAt = System.currentTimeMillis()))
            }
            Result.failure()
        }
    }
}

private class OwnerChanged : CancellationException()

internal suspend fun <T : Any> whileAccountActive(
    activeUid: StateFlow<Long>,
    owner: Long,
    block: suspend () -> T,
): T? {
    if (owner <= 0L || activeUid.value != owner) return null
    return try {
        coroutineScope {
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                activeUid.first { it != owner }
                this@coroutineScope.cancel(OwnerChanged())
            }
            try {
                ensureActive()
                block()
            } finally {
                watcher.cancel()
            }
        }
    } catch (_: OwnerChanged) {
        currentCoroutineContext().ensureActive()
        null
    }
}
