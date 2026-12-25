package com.pixiv.reader.core.download

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.await
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.common.download.mayEnqueue
import com.pixiv.reader.core.common.download.ownsDownload
import com.pixiv.reader.core.database.entity.target
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

fun interface NovelRetryRequestFactory {
    fun build(entry: DownloadEntryEntity, ownerUid: Long): OneTimeWorkRequest?
}

enum class DownloadDeleteResult { DELETED, BUSY, PERMISSION_DENIED, FAILED }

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

    private suspend fun <T> serialized(targetId: Long, block: suspend () -> T): T =
        withContext(Dispatchers.IO + NonCancellable) {
            operations[(targetId % operations.size).toInt().coerceAtLeast(0)].withLock { block() }
        }

    suspend fun enqueue(entry: DownloadEntryEntity, request: OneTimeWorkRequest): Boolean =
        enqueueIfNeeded(entry, request) { false } == Submission.ENQUEUED

    internal suspend fun enqueueIfNeeded(
        entry: DownloadEntryEntity,
        request: OneTimeWorkRequest,
        complete: (DownloadEntryEntity?) -> Boolean,
    ): Submission =
        serialized(entry.targetId) {
            val manager = WorkManager.getInstance(context)
            val tag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
            require(tag in request.tags)
            val owner = DownloadQueue.owner(request.tags) ?: return@serialized Submission.BUSY
            if (!ownsDownload(owner, session.loggedInUid)) return@serialized Submission.BUSY
            submitDownload(
                entry, claims, complete,
                read = { dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey) },
                write = { if (it == null) dao.delete(entry) else dao.upsert(it) },
                scheduled = { manager.hasUnfinishedDownload(tag) },
                schedule = {
                    check(ownsDownload(owner, session.loggedInUid))
                    manager.enqueueUniqueWork(tag, ExistingWorkPolicy.KEEP, request).await()
                },
            )
        }

    suspend fun reconcileOnStartup() = withContext(Dispatchers.IO) {
        val active = dao.observeActiveStatuses().first()
        if (active.isEmpty()) return@withContext
        val manager = WorkManager.getInstance(context)
        for (row in active) {
            val tag = DownloadQueue.workTag(row.targetType, row.targetId, row.format, row.scopeKey)
            val key = ArtifactKey.fromEntry(row.targetType, row.targetId, row.format, row.scopeKey)
            try {
                serialized(row.targetId) {
                    markOrphanedStandaloneDownload(
                        key, claims,
                        hasUnfinishedWork = { manager.hasUnfinishedDownload(tag) },
                        read = { dao.get(row.targetType, row.targetId, row.format, row.scopeKey) },
                        write = dao::upsert,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("DownloadCoordinator", "启动对账失败 key=$key", e)
            }
        }
    }

    private fun WorkManager.hasUnfinishedDownload(tag: String): Boolean =
        getWorkInfosForUniqueWork(tag).get().any { !it.state.isFinished }

    suspend fun retry(entry: DownloadEntryEntity): Boolean {
        val uid = session.loggedInUid
        if (uid <= 0L || !entry.retryable()) return false
        val request = when (entry.targetType) {
            "illust", "ugoira" -> DownloadQueue.buildIllustOrUgoiraWorkRequest(
                targetId = entry.targetId,
                isGif = entry.targetType == "ugoira",
                ugoiraFormat = UgoiraExportFormat.from(entry.format),
                workTag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey),
                ownerUid = uid,
                pageIndex = if (entry.targetType == "illust") DownloadQueue.retryPageIndex(entry.payloadJson, entry.scopeKey) else null,
                scopeKey = entry.scopeKey,
            )
            "novel" -> novelRetries.build(entry, uid) ?: return false
            else -> return false
        }
        return enqueue(entry, request)
    }

    suspend fun delete(entry: DownloadEntryEntity): DownloadDeleteResult = remove(entry, deleteFiles = true)

    suspend fun cancelActive() {
        dao.activeStandaloneEntries().forEach {
            remove(it, deleteFiles = false)
        }
    }

    private suspend fun remove(entry: DownloadEntryEntity, deleteFiles: Boolean): DownloadDeleteResult = serialized(entry.targetId) {
        val key = ArtifactKey.fromEntry(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        val tag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        suspend fun latest() = dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        suspend fun cancel() = WorkManager.getInstance(context).cancelAllWorkByTag(tag).await()
        try {
            if (!deleteFiles) {
                if (latest()?.canCancelFromNotification() != true) return@serialized DownloadDeleteResult.BUSY
                cancel()
            }
            val outcome = claims.withClaim(key, waitForRelease = !deleteFiles) {
                val current = latest() ?: return@withClaim DownloadDeleteResult.DELETED
                if (current.activeBatchId != null) return@withClaim DownloadDeleteResult.BUSY
                if (deleteFiles) {
                    if (current.copy(progress = entry.progress) != entry) return@withClaim DownloadDeleteResult.BUSY
                } else {
                    if (!current.canCancelFromNotification()) return@withClaim DownloadDeleteResult.BUSY
                    if (current.hasPublishedNovel) {
                        dao.upsert(current.copy(status = DownloadEntryEntity.STATUS_DONE, progress = 100))
                        return@withClaim DownloadDeleteResult.DELETED
                    }
                }
                val shared = deleteFiles && current.targetType == "illust" &&
                    dao.fileRefs(current.targetType, current.targetId).any { it.scopeKey != current.scopeKey }
                removeDownloadRecord(
                    path = if (deleteFiles && !shared) current.deletionPath(context.filesDir) else null,
                    deleteFile = { path ->
                        if (path.startsWith("content://")) deleteContent(Uri.parse(path))
                        else deletePrivateArtifact(context.filesDir, current, File(path))
                    },
                    deleteCheckpoint = {
                        !deleteFiles || current.targetType != "novel" ||
                            clearNovelCheckpoint(context.filesDir, current.targetId, current.format, current.scopeKey)
                    },
                    deleteRecord = {
                        if (deleteFiles && current.status != DownloadEntryEntity.STATUS_DONE) cancel()
                        dao.deleteIfUnowned(entry.targetType, entry.targetId, entry.format, entry.scopeKey) > 0
                    },
                )
            }
            (outcome as? ClaimOutcome.Acquired)?.value ?: DownloadDeleteResult.BUSY
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            DownloadDeleteResult.PERMISSION_DENIED
        } catch (e: Exception) {
            Log.w("DownloadCoordinator", "取消或删除失败 key=$key", e)
            DownloadDeleteResult.FAILED
        }
    }

    private fun deleteContent(uri: Uri): Boolean {
        val resolver = context.contentResolver
        val deleted = try {
            if (DocumentsContract.isTreeUri(uri) || DocumentsContract.isDocumentUri(context, uri)) {
                DocumentsContract.deleteDocument(resolver, uri)
            } else {
                resolver.delete(uri, null, null) > 0
            }
        } catch (_: FileNotFoundException) {
            false
        }
        if (deleted) return true
        // 删除失败也可能是文件已被外部移除，空游标表示查无记录，null 表示无法确认。
        return try {
            resolver.query(uri, null, null, null, null)?.use { it.count == 0 } == true
        } catch (_: FileNotFoundException) {
            true
        }
    }
}

internal fun DownloadEntryEntity.canCancelFromNotification(): Boolean =
    target.canCancel(status, activeBatchId != null)

private fun DownloadEntryEntity.retryable(): Boolean {
    if (!target.canRetry(status, activeBatchId != null)) return false
    if (targetType != "illust") return true
    return try {
        val page = DownloadQueue.retryPageIndex(payloadJson, scopeKey)
        page == null || pageCount <= 0 || page < pageCount
    } catch (_: RuntimeException) {
        false
    }
}

internal suspend fun markOrphanedStandaloneDownload(
    key: String,
    claims: DownloadClaimRegistry,
    hasUnfinishedWork: suspend () -> Boolean,
    read: suspend () -> DownloadEntryEntity?,
    write: suspend (DownloadEntryEntity) -> Unit,
) {
    // 调用方持有调度锁；先查 WorkManager，避免正常运行的 Worker 与对账争抢产物。
    if (hasUnfinishedWork()) return
    claims.withClaim(key) {
        val current = read() ?: return@withClaim
        if (current.canCancelFromNotification()) {
            // 索引不含账号归属，不按当前账号自动重排；保留产物和原任务范围供手动重试。
            write(current.copy(status = DownloadEntryEntity.STATUS_FAILED, updatedAt = System.currentTimeMillis()))
        }
    }
}

internal suspend fun removeDownloadRecord(
    path: String?,
    deleteFile: (String) -> Boolean,
    deleteCheckpoint: () -> Boolean = { true },
    deleteRecord: suspend () -> Boolean,
): DownloadDeleteResult {
    if (!path.isNullOrBlank() && !deleteFile(path)) return DownloadDeleteResult.FAILED
    if (!deleteCheckpoint()) return DownloadDeleteResult.FAILED
    return if (deleteRecord()) DownloadDeleteResult.DELETED else DownloadDeleteResult.BUSY
}

internal fun deletePrivateArtifact(filesDir: File, entry: DownloadEntryEntity, file: File): Boolean {
    if (!file.inside(filesDir)) return false
    val root = filesDir.canonicalFile
    val target = file.canonicalFile
    if (target == root || !target.toPath().startsWith(root.toPath())) return false
    return when {
        java.nio.file.Files.notExists(target.toPath()) -> true
        target.isFile -> target.delete()
        entry.targetType == "illust" && target == File(root, "Downloads/pixiv_${entry.targetId}") ->
            deleteTree(root, target)
        // 旧版动图在途记录指向各格式共享的目录，不能整体删除。
        else -> entry.targetType == "ugoira" && target == File(root, "Downloads/ugoira_${entry.targetId}")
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
        if (!entry.target.supported) return@withClaim Submission.BUSY
        if (entry.status == DownloadEntryEntity.STATUS_FAILED && (previous != entry || !entry.retryable())) {
            return@withClaim Submission.BUSY
        }
        if (complete(previous)) return@withClaim Submission.COMPLETE
        // 失败条目可能仍在 WorkManager 退避中，不能仅凭 Room 状态判断任务是否结束。
        if (!mayEnqueue(previous?.status, previous?.activeBatchId != null, scheduled(), complete = false)) {
            return@withClaim Submission.BUSY
        }
        val pending = entry.copy(
            status = DownloadEntryEntity.STATUS_PENDING,
            localPath = when (entry.targetType) {
                "novel" -> previous?.localPath
                "illust" -> entry.localPath?.takeIf { it.isNotBlank() } ?: previous?.localPath
                else -> entry.localPath
            },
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
