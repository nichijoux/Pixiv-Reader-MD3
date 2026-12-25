package com.pixiv.reader.core.download

import androidx.work.ListenableWorker.Result
import com.pixiv.reader.core.common.download.ownsDownload
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.session.SessionRepository
import java.io.File
import java.nio.file.Files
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
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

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
        val generation = sessions.session.snapshot().generation
        return whileAccountActive(sessions.activeUid, owner, {
            ownsDownload(owner, sessions.session.loggedInUid, sessions.session.snapshot().generation == generation)
        }, block) ?: run {
            val entry = dao.get(type, id, format, scopeKey)
            if (entry?.canCancelFromNotification() == true) {
                dao.upsert(entry.copy(status = DownloadEntryEntity.STATUS_FAILED, updatedAt = System.currentTimeMillis()))
            }
            Result.failure()
        }
    }
}

private class OwnerChanged : CancellationException()

private class DownloadSession(val owner: Long, val current: () -> Boolean) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<DownloadSession>
}

// 阻塞写盘结束后，账号观察协程可能尚未运行。发布前同步复核会话代次。
suspend fun ensureDownloadActive() = ensureDownloadActive(currentCoroutineContext())

fun ensureDownloadActive(context: CoroutineContext) {
    context.ensureActive()
    if (context[DownloadSession]?.current?.invoke() == false) throw OwnerChanged()
}

// 同一产物锁内切换断点。当前账号仍用旧路径，暂时离开的账号保留原字节和发布回执。
suspend fun bindDownloadCheckpoint(path: File, directory: Boolean = false) {
    ensureDownloadActive()
    val uid = currentCoroutineContext()[DownloadSession]?.owner
    if (uid == null) {
        if (directory) check(path.isDirectory || path.mkdirs())
        return
    }
    require(uid > 0 && (directory || path.name.endsWith(".part")))
    val marker = if (directory) File(path, ".owner") else File(path.parentFile, ".${path.name}.owner")
    fun parked(id: Long) = File(path.parentFile, "${path.name}.uid_$id")
    val old = if (marker.exists()) marker.readText().toLong().also { require(it > 0) } else null
    if (old != null && old != uid && path.exists()) {
        Files.move(path.toPath(), parked(old).toPath())
    }
    if (!directory && old != uid) writePublicationReceipt(marker, uid.toString())
    if (!path.exists() && parked(uid).exists()) {
        Files.move(parked(uid).toPath(), path.toPath())
    }
    if (directory) {
        check(path.isDirectory || path.mkdirs())
        if (!marker.exists()) writePublicationReceipt(marker, uid.toString())
        else check(marker.readText() == uid.toString())
    }
    ensureDownloadActive()
}

internal suspend fun <T : Any> whileAccountActive(
    activeUid: StateFlow<Long>,
    owner: Long,
    current: () -> Boolean = { ownsDownload(owner, activeUid.value) },
    block: suspend () -> T,
): T? {
    if (!current()) return null
    return try {
        coroutineScope {
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                activeUid.first { it != owner }
                this@coroutineScope.cancel(OwnerChanged())
            }
            try {
                ensureActive()
                withContext(DownloadSession(owner, current)) {
                    ensureDownloadActive()
                    block().also { ensureDownloadActive() }
                }
            } finally {
                watcher.cancel()
            }
        }
    } catch (_: OwnerChanged) {
        currentCoroutineContext().ensureActive()
        null
    }
}
