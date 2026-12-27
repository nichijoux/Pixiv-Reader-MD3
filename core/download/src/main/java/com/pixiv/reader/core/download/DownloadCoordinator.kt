package com.pixiv.reader.core.download

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.await
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.common.download.DownloadRow
import com.pixiv.reader.core.common.download.partialSelection
import com.pixiv.reader.core.common.download.ownsDownload
import com.pixiv.reader.core.database.dao.DownloadListDao
import com.pixiv.reader.core.database.dao.NovelExportRow
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.database.entity.target
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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

@Singleton
class DownloadCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: DownloadEntryDao,
    private val lists: DownloadListDao,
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

    // 详情和系列页可能从不同分册发起同一次导出。只串行化选键和提交，执行仍由各自的 Worker 负责。
    private val novelSubmissions = Mutex()

    suspend fun enqueueNovel(entry: DownloadEntryEntity, ownerUid: Long): String? = withContext(Dispatchers.IO) {
        novelSubmissions.withLock {
            if (!ownsDownload(ownerUid, session.loggedInUid)) return@withLock null
            val rows = lists.observeNovelExports(entry.targetId, entry.seriesId).first()
            val selected = selectNovelSubmission(entry, rows) {
                dao.get("novel", it.targetId, it.format, it.scopeKey)
            } ?: return@withLock null
            val request = novelRetries.build(selected, ownerUid) ?: return@withLock null
            selected.scopeKey.takeIf { enqueueIfNeeded(selected, request) { false } == Submission.ENQUEUED }
        }
    }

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

    suspend fun retry(entry: DownloadEntryEntity, generation: Long): Boolean {
        val uid = session.loggedInUid
        if (uid <= 0L || generation != session.snapshot().generation || !entry.downloadRow().canRetry) return false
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
            "novel" -> return enqueueNovel(entry, uid) != null
            else -> return false
        }
        return enqueueIfNeeded(entry, request) { false } == Submission.ENQUEUED
    }

    suspend fun cancelOrDelete(
        entry: DownloadEntryEntity,
        generation: Long,
        deleteFiles: Boolean = false,
    ): DownloadDeleteResult {
        val row = entry.downloadRow()
        if (!row.canCancel && !row.canRemove) return DownloadDeleteResult.BUSY
        return remove(entry, row.canRemove, generation, deleteFiles)
    }

    suspend fun cancelActive() {
        val generation = session.snapshot().generation
        dao.activeStandaloneEntries().forEach { remove(it, removeRecord = false, generation) }
    }

    private suspend fun remove(
        entry: DownloadEntryEntity,
        removeRecord: Boolean,
        generation: Long,
        removeExports: Boolean = false,
    ): DownloadDeleteResult = serialized(entry.targetId) {
        val key = ArtifactKey.fromEntry(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        val tag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        suspend fun latest() = dao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
        suspend fun cancel() = WorkManager.getInstance(context).cancelAllWorkByTag(tag).await()
        try {
            if (generation != session.snapshot().generation) return@serialized DownloadDeleteResult.BUSY
            if (!removeRecord) {
                val stopped = settleInterruptedDownload(
                    row = DownloadEntryEntity::downloadRow,
                    read = ::latest,
                    cancel = { active ->
                        val same = active.sameRecord(entry) && generation == session.snapshot().generation
                        if (same) cancel()
                        same
                    },
                    exclusive = { claims.exclusive(key, wait = true, it) },
                    commit = { active -> active.cancelledRecord()?.let { dao.upsert(it) } },
                )
                return@serialized if (stopped) DownloadDeleteResult.DELETED else DownloadDeleteResult.BUSY
            }
            val outcome = claims.withClaims(ArtifactKey.claims(entry.target, deleting = true)) {
                val current = latest() ?: return@withClaims DownloadDeleteResult.DELETED
                if (generation != session.snapshot().generation || !current.sameRecord(entry) || !current.downloadRow().canRemove) {
                    return@withClaims DownloadDeleteResult.BUSY
                }
                val uid = session.loggedInUid
                fun active() {
                    check(uid > 0 && uid == session.loggedInUid && generation == session.snapshot().generation)
                }
                if (removeExports) {
                    active()
                    val refs = dao.fileRefs()
                    deleteSavedFiles(context.filesDir, current, refs, uid, ::active) { uri, digest ->
                        deletePublishedUri(context, uri, digest, ::active)
                    }
                    active()
                }
                val shared = !removeExports && current.targetType == "illust" &&
                    dao.fileRefs(current.targetType, current.targetId).any { it.scopeKey != current.scopeKey }
                removeDownloadRecord(
                    path = if (!removeExports && !shared) current.deletionPath(context.filesDir) else null,
                    deleteFile = { path -> deletePrivateArtifact(context.filesDir, current, File(path)) },
                    deleteCheckpoint = {
                        removeExports || current.targetType != "novel" ||
                            clearNovelCheckpoint(context.filesDir, current.targetId, current.format, current.scopeKey)
                    },
                    deleteRecord = {
                        if (current.status != DownloadEntryEntity.STATUS_DONE) cancel()
                        if (removeExports) active()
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
}

internal suspend fun selectNovelSubmission(
    entry: DownloadEntryEntity,
    rows: List<NovelExportRow>,
    read: suspend (NovelExportRow) -> DownloadEntryEntity?,
): DownloadEntryEntity? {
    if (entry.targetType != "novel" || !entry.target.supported) return null
    fun DownloadEntryEntity.selection() =
        NovelExportRow(targetId, seriesId, format, scopeKey, status, payloadJson).exportTarget()
    val target = entry.selection() ?: return null
    var failed: NovelExportRow? = null
    for (row in rows) {
        if (row.format != entry.format || row.exportTarget() != target) continue
        if (DownloadStatus.read(row.status) != DownloadStatus.FAILED) return null
        if (failed == null) failed = row
    }
    // 列表重试保留用户选中的完整键。详情重试复用最近一次失败的旧键与断点。
    if (DownloadStatus.read(entry.status) == DownloadStatus.FAILED || failed == null) return entry
    return read(failed)?.takeIf { it.selection() == target && it.downloadRow().canRetry }
}

internal fun DownloadEntryEntity.canCancelFromNotification(): Boolean =
    target.canCancel(status, activeBatchId != null)

internal fun DownloadEntryEntity.sameRecord(expected: DownloadEntryEntity) =
    copy(progress = expected.progress) == expected

internal fun DownloadEntryEntity.cancelledRecord(): DownloadEntryEntity? = when {
    !canCancelFromNotification() -> null
    hasPublishedNovel -> copy(status = DownloadEntryEntity.STATUS_DONE, progress = 100)
    else -> copy(status = DownloadEntryEntity.STATUS_CANCELLED, updatedAt = System.currentTimeMillis())
}

fun DownloadEntryEntity.downloadRow(): DownloadRow {
    val managed = activeBatchId != null
    val valid = if (managed || DownloadStatus.read(status) != DownloadStatus.FAILED) true else when (targetType) {
        "illust" -> try {
            val page = DownloadQueue.retryPageIndex(payloadJson, scopeKey)
            page == null || pageCount <= 0 || page < pageCount
        } catch (_: RuntimeException) {
            false
        }
        "novel" -> format != "PIXIV" && when (scopeKey) {
            "" -> true
            "series" -> (seriesId ?: 0L) > 0L
            else -> partialSelection(seriesId, scopeKey, payloadJson) != null
        }
        else -> targetType == "ugoira"
    }
    return DownloadRow(target, status, managed, valid)
}

internal suspend fun markOrphanedStandaloneDownload(
    key: String,
    claims: DownloadClaimRegistry,
    hasUnfinishedWork: suspend () -> Boolean,
    read: suspend () -> DownloadEntryEntity?,
    write: suspend (DownloadEntryEntity) -> Unit,
) {
    settleInterruptedDownload(
        row = DownloadEntryEntity::downloadRow,
        read = read,
        scheduled = hasUnfinishedWork,
        exclusive = { claims.exclusive(key, wait = false, it) },
        commit = { current ->
            // 索引没有账号归属，保留原范围与断点供手动重试。
            write(current.copy(status = DownloadEntryEntity.STATUS_FAILED, updatedAt = System.currentTimeMillis()))
        },
    )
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
        submitOnce(
            target = entry.target,
            read = read,
            row = DownloadEntryEntity::downloadRow,
            retry = entry.takeIf { DownloadStatus.read(it.status) == DownloadStatus.FAILED },
            complete = complete,
            scheduled = scheduled,
            pending = { previous ->
                entry.copy(
                    status = DownloadEntryEntity.STATUS_PENDING,
                    localPath = when (entry.targetType) {
                        "novel" -> previous?.localPath
                        "illust" -> entry.localPath?.takeIf { it.isNotBlank() } ?: previous?.localPath
                        else -> entry.localPath
                    },
                    activeBatchId = null,
                    updatedAt = System.currentTimeMillis(),
                )
            },
            write = write,
            schedule = { schedule() },
        )
    }
    return (outcome as? ClaimOutcome.Acquired)?.value ?: Submission.BUSY
}
