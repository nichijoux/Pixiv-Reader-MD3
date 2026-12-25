package com.pixiv.reader.core.download

import android.content.Context
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadFileRef
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.attribute.BasicFileAttributes
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class DownloadUsage internal constructor(
    val downloads: Long,
    val checkpoints: Long,
    val other: Long,
    internal val unused: List<UnusedDirectory>,
) {
    val orphaned = unused.sumOf { if (it.type == "novel") 0L else it.bytes }
    val unusedCheckpoints = unused.sumOf { if (it.type == "novel") it.bytes else 0L }
    val reclaimable = orphaned + unusedCheckpoints
}

internal data class UnusedDirectory(
    val dir: File,
    val type: String,
    val id: Long,
    val format: String,
    val scope: String,
    val files: Map<File, FileStamp>,
) {
    val bytes = files.values.sumOf { it.size }
    val keys: List<String> get() = when (type) {
        "ugoira" -> listOf(ArtifactKey.ugoiraFramesLock(id)) + listOf("ZIP", "MP4", "GIF").map { ArtifactKey.ugoira(id, it) }
        "illust" -> listOf(ArtifactKey.illust(id, scope), ArtifactKey.illustFiles(id))
        else -> listOf(ArtifactKey.fromEntry(type, id, format, scope))
    }
}

internal data class FileStamp(val size: Long, val modified: Long, val key: Any?)

class DownloadStorage @Inject constructor(
    @ApplicationContext context: Context,
    private val dao: DownloadEntryDao,
    private val batches: BatchDownloadDao,
    private val claims: DownloadClaimRegistry,
) {
    private val files = context.filesDir

    suspend fun scan(): DownloadUsage = withContext(Dispatchers.IO) {
        scanDownloads(files, dao.fileRefs())
    }

    suspend fun clean(snapshot: DownloadUsage): Long = withContext(Dispatchers.IO) {
        cleanUnused(files, snapshot, claims) { type, id -> dao.fileRefs(type, id) }
    }

    // Worker 可能持有产物锁并等待调度锁提交续跑，调用方必须先释放调度锁。
    suspend fun cleanCancelledBatch(batchId: Long) = withContext(Dispatchers.IO) {
        if (batches.getBatch(batchId)?.status != BatchDownloadEntity.STATUS_CANCELLED) return@withContext
        for (row in dao.batchEntries(batchId)) {
            val key = ArtifactKey.fromEntry(row.targetType, row.targetId, row.format, row.scopeKey)
            claims.withClaim(key, waitForRelease = true) {
                cleanClaimedItem(batchId, row.targetType, row.targetId, row.format, row.scopeKey)
            }
        }
    }

    internal suspend fun cleanClaimedItem(batchId: Long, type: String, id: Long, format: String, scopeKey: String) {
        val current = dao.get(type, id, format, scopeKey) ?: return
        if (current.activeBatchId != batchId) return
        val restored = if (type == "illust" && current.status != "done") {
            val result = claims.withClaim(ArtifactKey.illustFiles(id), waitForRelease = true) {
                if (dao.fileRefs(type, id).any { it.scopeKey != scopeKey }) null else cancelBatchEntry(files, current)
            }
            when (result) {
                ClaimOutcome.Busy -> return
                is ClaimOutcome.Acquired -> result.value
            }
        } else {
            cancelBatchEntry(files, current)
        }
        if (restored != null) {
            dao.upsert(restored)
        } else {
            dao.deleteUnfinishedForBatchItem(type, id, format, scopeKey, batchId)
        }
    }
}

private val imageDirectory = Regex("""(pixiv|ugoira)_([1-9]\d*)""")
private val parkedCheckpoint = Regex("""\.uid_[1-9]\d*$""")
private val pageFile = Regex(
    """p_\d+\.jpg(?:\.part(?:\.uid_[1-9]\d*)?|\.bak)?|\.p_\d+\.jpg\.(?:gallery|part\.owner)(?:\.tmp)?""",
)
private val chapterFile = Regex(
    """chapter_\d+_\d+\.json|\.(?:committed_path(?:_[a-f0-9]{64})?|owner)(?:\.tmp)?|\.epub(?:-image)?\.part""",
)

private fun File.activePath(): File {
    val original = name.replace(parkedCheckpoint, "")
    return if (name != original && novelCheckpointName.matches(original)) File(parentFile, original) else this
}
private val frameFile = Regex("""\d+\.(?:jpg|jpeg|png|webp|gif)|frame-\d+\.part""")
private val archivePart = Regex("""\.?ugoira(?:_mp4_source)?\.zip\.part(?:\.uid_[1-9]\d*|\.owner(?:\.tmp)?)?""")

private fun File.stamp(): FileStamp? {
    val attrs = Files.readAttributes(toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    if (!attrs.isRegularFile) return null
    return FileStamp(attrs.size(), attrs.lastModifiedTime().toMillis(), attrs.fileKey())
}

private fun File.children(): Array<File> = listFiles() ?: if (Files.notExists(toPath(), NOFOLLOW_LINKS)) {
    emptyArray()
} else {
    throw IOException("Cannot list private download directory")
}

private fun File.sizeOnDisk(): Long = when {
    Files.isDirectory(toPath(), NOFOLLOW_LINKS) -> children().sumOf { it.sizeOnDisk() }
    else -> stamp()?.size ?: 0L
}

// 只识别应用生成的私有目录。陌生文件、符号链接、旧版相册和独立导出的书籍都不参与清理。
private fun inspectUnused(dir: File, novels: Boolean): UnusedDirectory? {
    val parts = (if (novels) novelCheckpointName else imageDirectory).matchEntire(dir.activePath().name)
        ?.groupValues ?: return null
    val type = if (novels) "novel" else if (parts[1] == "pixiv") "illust" else "ugoira"
    val id = parts[if (novels) 1 else 2].toLongOrNull() ?: return null
    val files = mutableMapOf<File, FileStamp>()
    for (file in dir.children()) {
        val name = file.name
        when (type) {
            "illust" -> if (!pageFile.matches(name)) return null
            "novel" -> if (!chapterFile.matches(name)) return null
            else -> when (name) {
                "frames", "frames_export" -> {
                    if (!Files.isDirectory(file.toPath(), NOFOLLOW_LINKS)) return null
                    for (frame in file.children()) {
                        if (!frameFile.matches(frame.name)) return null
                        files[frame] = frame.stamp() ?: return null
                    }
                    continue
                }
                "ugoira.zip", "ugoira_mp4_source.zip", "frame_delays.json", "frame_delays.json.tmp",
                "ugoira_$id.gif", "ugoira_$id.mp4", "ugoira_$id.gif.tmp", "ugoira_$id.mp4.tmp",
                ".ugoira_$id.gif.gallery", ".ugoira_$id.mp4.gallery",
                ".ugoira_$id.gif.gallery.tmp", ".ugoira_$id.mp4.gallery.tmp" -> Unit
                else -> if (!archivePart.matches(name)) return null
            }
        }
        files[file] = file.stamp() ?: return null
    }
    val scope = if (novels) parts[3].let { if (it == "single") "" else it } else ""
    return UnusedDirectory(dir, type, id, if (novels) parts[2] else "", scope, files)
}

private fun protectedPaths(files: File, refs: List<DownloadFileRef>): Set<File> = buildSet {
    val root = File(files, "Downloads")
    for (ref in refs) {
        when (ref.targetType) {
            "illust" -> add(File(root, "pixiv_${ref.targetId}"))
            "ugoira" -> add(File(root, "ugoira_${ref.targetId}"))
            "novel" -> checkpointPath(files, ref.targetId, ref.format, ref.scopeKey)?.let { add(it) }
        }
        var file = ref.localPath?.let(::File)?.takeIf { it.isAbsolute }?.normalize() ?: continue
        while (file != root && file.toPath().startsWith(root.toPath())) {
            add(file)
            file = file.parentFile ?: break
        }
    }
}

internal suspend fun scanDownloads(files: File, refs: List<DownloadFileRef>): DownloadUsage {
    val root = File(files, "Downloads")
    val protected = protectedPaths(files, refs)
    val unused = mutableListOf<UnusedDirectory>()
    var downloads = 0L
    var checkpoints = 0L
    var other = 0L
    suspend fun scan(parent: File, novels: Boolean) {
        if (!parent.inside(files)) return
        for (file in parent.children()) {
            currentCoroutineContext().ensureActive()
            val directory = Files.isDirectory(file.toPath(), NOFOLLOW_LINKS)
            if (!novels && directory && file.name == "novels") {
                scan(file, true)
                continue
            }
            val candidate: UnusedDirectory?
            val bytes: Long
            try {
                candidate = if (directory && file.activePath() !in protected) inspectUnused(file, novels) else null
                bytes = candidate?.bytes ?: file.sizeOnDisk()
            } catch (_: NoSuchFileException) {
                // 下载完成时 .part 可能刚被替换，本次不把变化中的目录列入清理。
                continue
            }
            if (candidate != null) unused += candidate
            when {
                novels && directory && novelCheckpointName.matches(file.activePath().name) -> checkpoints += bytes
                file in protected -> downloads += bytes
                candidate == null -> other += bytes
            }
        }
    }
    scan(root, false)
    return DownloadUsage(downloads, checkpoints, other, unused)
}

internal suspend fun cleanUnused(
    files: File,
    snapshot: DownloadUsage,
    claims: DownloadClaimRegistry,
    references: suspend (String, Long) -> List<DownloadFileRef>,
): Long {
    var removed = 0L
    for (item in snapshot.unused) {
        currentCoroutineContext().ensureActive()
        claims.withClaims(item.keys) {
            // 确认框打开后可能重新入队。锁内复查数据库及每个文件，只删除确认过的内容。
            if (!item.dir.inside(files) || item.dir.activePath() in protectedPaths(files, references(item.type, item.id))) return@withClaims
            try {
                if (inspectUnused(item.dir, item.type == "novel") != item) return@withClaims
                for ((file, stamp) in item.files) {
                    currentCoroutineContext().ensureActive()
                    if (file.inside(files) && file.stamp() == stamp && file.delete()) removed += stamp.size
                }
                currentCoroutineContext().ensureActive()
                if (item.type == "ugoira") {
                    File(item.dir, "frames").delete()
                    File(item.dir, "frames_export").delete()
                }
                item.dir.delete()
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                // 文件已变化或不可读，跳过本目录，结果按实际删除的字节数汇总。
            }
        }
    }
    return removed
}
