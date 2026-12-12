package com.pixiv.reader.core.download

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.await
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

fun interface NovelRetryRequestFactory {
    fun build(entry: DownloadEntryEntity, ownerUid: Long): OneTimeWorkRequest?
}

internal enum class Submission { ENQUEUED, COMPLETE, BUSY }

@Singleton
class DownloadCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: DownloadEntryDao,
    private val claims: DownloadClaimRegistry,
    private val session: SessionManager,
    private val novelRetries: NovelRetryRequestFactory,
) {
    // 先串行化同一作品的调度操作，再认领产物。取消执行中的 Worker 要先停任务，才能拿到它持有的产物锁。
    private val operations = Array(32) { Mutex() }

    private suspend fun <T> serialized(entry: DownloadEntryEntity, block: suspend () -> T): T =
        withContext(Dispatchers.IO + NonCancellable) {
            operations[(entry.targetId % operations.size).toInt().coerceAtLeast(0)].withLock { block() }
        }

    suspend fun enqueue(entry: DownloadEntryEntity, request: OneTimeWorkRequest): Boolean =
        enqueueIfNeeded(entry, request) { false } == Submission.ENQUEUED

    internal suspend fun enqueueIfNeeded(
        entry: DownloadEntryEntity,
        request: OneTimeWorkRequest,
        complete: (DownloadEntryEntity?) -> Boolean,
    ): Submission =
        serialized(entry) {
            val manager = WorkManager.getInstance(context)
            val tag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
            require(tag in request.tags)
            submitDownload(
                entry, claims, complete,
                read = { dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey) },
                write = { if (it == null) dao.delete(entry) else dao.upsert(it) },
                scheduled = { manager.getWorkInfosForUniqueWork(tag).get().any { !it.state.isFinished } },
                schedule = { manager.enqueueUniqueWork(tag, ExistingWorkPolicy.KEEP, request).await() },
            )
        }

    suspend fun retry(entry: DownloadEntryEntity): Boolean {
        val uid = session.loggedInUid
        if (uid <= 0L || entry.status != DownloadEntryEntity.STATUS_FAILED) return false
        val request = when (entry.targetType) {
            "illust", "ugoira" -> DownloadQueue.buildIllustOrUgoiraWorkRequest(
                targetId = entry.targetId,
                isGif = entry.targetType == "ugoira",
                ugoiraFormat = UgoiraExportFormat.from(entry.format),
                workTag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey),
                ownerUid = uid,
            )
            "novel" -> novelRetries.build(entry, uid) ?: return false
            else -> return false
        }
        return enqueue(entry, request)
    }

    suspend fun delete(entry: DownloadEntryEntity): Boolean = remove(entry, deleteFiles = true)

    suspend fun cancelActive() {
        dao.observeAll().first().filter { it.canCancelFromNotification() }.forEach {
            remove(it, deleteFiles = false)
        }
    }

    private suspend fun remove(entry: DownloadEntryEntity, deleteFiles: Boolean): Boolean = serialized(entry) {
        val key = ArtifactKey.fromEntry(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        val tag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        suspend fun latest() = dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        suspend fun cancel() = WorkManager.getInstance(context).cancelAllWorkByTag(tag).await()
        try {
            if (!deleteFiles) {
                if (latest()?.canCancelFromNotification() != true) return@serialized false
                cancel()
            }
            val outcome = claims.withClaim(key, retryCount = if (deleteFiles) 0 else 20, retryDelayMs = 50) {
                val current = latest() ?: return@withClaim false
                if (current.activeBatchId != null) return@withClaim false
                if (deleteFiles) {
                    if (current != entry) return@withClaim false
                    if (current.status != DownloadEntryEntity.STATUS_DONE) cancel()
                } else {
                    if (!current.canCancelFromNotification()) return@withClaim false
                    if (current.hasPublishedNovel) {
                        dao.upsert(current.copy(status = DownloadEntryEntity.STATUS_DONE, progress = 100))
                        return@withClaim true
                    }
                }
                if (dao.deleteIfUnowned(entry.targetType, entry.targetId, entry.format, entry.scopeKey) == 0) {
                    return@withClaim false
                }
                if (deleteFiles) current.localPath?.let { path ->
                    if (path.startsWith("content://")) context.contentResolver.delete(Uri.parse(path), null, null)
                    else deletePrivateArtifact(context.filesDir, current, File(path))
                }
                true
            }
            outcome is ClaimOutcome.Acquired && outcome.value
        } catch (e: Exception) {
            Log.w("DownloadCoordinator", "取消或删除失败 key=$key", e)
            false
        }
    }
}

internal fun DownloadEntryEntity.canCancelFromNotification(): Boolean =
    activeBatchId == null &&
        (status == DownloadEntryEntity.STATUS_DOWNLOADING || status == DownloadEntryEntity.STATUS_PENDING)

internal fun deletePrivateArtifact(filesDir: File, entry: DownloadEntryEntity, file: File) {
    val root = filesDir.canonicalFile
    val target = file.canonicalFile
    if (target == root || !target.toPath().startsWith(root.toPath())) return
    // 旧版待下载动图指向多种格式共用的目录，只有插画拥有整个作品目录。
    if (target.isFile) {
        target.delete()
    } else if (entry.targetType == "illust" && target == File(root, "Downloads/pixiv_${entry.targetId}")) {
        target.deleteRecursively()
    }
}

internal suspend fun submitDownload(
    entry: DownloadEntryEntity,
    claims: DownloadClaimRegistry,
    complete: (DownloadEntryEntity?) -> Boolean,
    read: suspend () -> DownloadEntryEntity?,
    write: suspend (DownloadEntryEntity?) -> Unit,
    scheduled: suspend () -> Boolean,
    schedule: suspend () -> Unit,
): Submission {
    val key = ArtifactKey.fromEntry(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
    val outcome = claims.withClaim(key) {
        val previous = read()
        if (entry.status == DownloadEntryEntity.STATUS_FAILED && previous != entry) return@withClaim Submission.BUSY
        if (complete(previous)) return@withClaim Submission.COMPLETE
        // 失败条目可能仍在 WorkManager 退避中，不能仅凭 Room 状态判断任务是否结束。
        if (previous?.activeBatchId != null || scheduled()) return@withClaim Submission.BUSY
        val pending = entry.copy(
            status = DownloadEntryEntity.STATUS_PENDING,
            localPath = if (entry.targetType == "novel") previous?.localPath else entry.localPath,
            activeBatchId = null,
            updatedAt = System.currentTimeMillis(),
        )
        write(pending)
        try {
            schedule()
        } catch (e: Exception) {
            if (read() == pending) write(previous)
            throw e
        }
        Submission.ENQUEUED
    }
    return (outcome as? ClaimOutcome.Acquired)?.value ?: Submission.BUSY
}
