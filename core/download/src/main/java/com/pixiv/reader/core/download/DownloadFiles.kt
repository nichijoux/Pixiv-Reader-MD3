package com.pixiv.reader.core.download

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.pixiv.reader.core.common.download.completeFile
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

@RequiresApi(Build.VERSION_CODES.Q)
fun ContentResolver.finishPublication(uri: Uri, active: () -> Unit, recovered: Boolean = false): Int {
    require(uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY)
    if (recovered) {
        val pending = query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)?.use {
            check(it.moveToFirst())
            it.getInt(0)
        }
        if (pending == 0) return 1
        check(pending == 1)
    }
    val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
    active()
    return update(uri, values, null, null).also { check(it == 1) }
}

fun ContentResolver.checkPublishedSize(uri: Uri, expected: Long) {
    val size = openAssetFileDescriptor(uri, "r")?.use { it.length }
    check(size == -1L || (size != null && completeFile(size, expected)))
}

// 回执与正式文件同样需要完整替换，避免进程在写 URI 中途退出后重复发布。
fun writePublicationReceipt(file: File, value: String) {
    val pending = File(file.parentFile, "${file.name}.tmp")
    try {
        pending.outputStream().use {
            it.write(value.encodeToByteArray())
            it.fd.sync()
        }
        Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        pending.delete()
    }
}

internal val novelCheckpointName =
    Regex("""\.export_([1-9]\d*)_(TXT|EPUB|PDF|MARKDOWN|DOCX)_(single|series|partial(?:_[a-f0-9]{64})?)""")

internal fun checkpointPath(filesDir: File, id: Long, format: String, scope: String): File? {
    val name = ".export_${id}_${format}_${scope.ifEmpty { "single" }}"
    if (!novelCheckpointName.matches(name) || scope == "single") return null
    return File(filesDir, "Downloads/novels/$name")
}

fun novelCheckpointDirectory(filesDir: File, id: Long, format: String, scope: String): File =
    requireNotNull(checkpointPath(filesDir, id, format, scope)).also { require(it.inside(filesDir)) }

// 历史行仅拥有本应用的缓存。小说、相册和用户授权目录中的导出不随行删除。
internal fun DownloadEntryEntity.deletionPath(filesDir: File): String? {
    if (targetId <= 0L) return null
    val root = File(filesDir, "Downloads")
    val path = localPath?.takeIf { it.isNotBlank() }
    return when (targetType) {
        "illust" -> File(root, "pixiv_$targetId").path.takeIf { path == null || path == it }
        "ugoira" -> {
            val dir = File(root, "ugoira_$targetId")
            val name = when (format) {
                "ZIP" -> "ugoira.zip"
                "MP4", "GIF" -> "ugoira_$targetId.${format.lowercase()}"
                else -> return null
            }
            path?.takeIf { it == dir.path || it == File(dir, name).path }
        }
        else -> null
    }
}

internal fun File.inside(root: File): Boolean {
    val parent = root.absoluteFile.toPath().normalize()
    var path = absoluteFile.toPath()
    if (!path.startsWith(parent) || path == parent || path != path.normalize()) return false
    while (path != parent) {
        if (Files.isSymbolicLink(path)) return false
        path = path.parent
    }
    return true
}

// 不跟随链接。目录无法完整删除时返回失败，让下载记录可重试。
internal fun deleteTree(root: File, dir: File): Boolean {
    if (!dir.inside(root)) return false
    val path = dir.toPath()
    if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return true
    if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return false
    return try {
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (!attrs.isRegularFile) throw IOException("Unexpected download file")
                Files.deleteIfExists(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                Files.deleteIfExists(dir)
                return FileVisitResult.CONTINUE
            }
        })
        true
    } catch (_: IOException) {
        false
    }
}

fun clearNovelCheckpoint(filesDir: File, id: Long, format: String, scope: String): Boolean =
    checkpointPath(filesDir, id, format, scope)?.let { deleteTree(filesDir, it) } ?: true

// 仅在持有该产物锁、确认仍归取消批次所有后调用。清理失败保留可重试记录。
internal fun cancelBatchEntry(filesDir: File, entry: DownloadEntryEntity): DownloadEntryEntity? {
    val published = entry.status == DownloadEntryEntity.STATUS_DONE
    if (!published) {
        val receipt = when (entry.targetType) {
            "illust" -> File(filesDir, "Downloads/pixiv_${entry.targetId}").listFiles()
                ?.any { it.name.endsWith(".gallery") && publishedFile(it.toPath()) }
            "novel" -> checkpointPath(filesDir, entry.targetId, entry.format, entry.scopeKey)?.listFiles()
                ?.any { it.name.startsWith(".committed_path") && publishedFile(it.toPath()) }
            else -> false
        }
        // 取消可发生在外部文件公开后、索引确认前，重试需要原回执和快照。
        if (receipt == true) return entry.copy(status = DownloadEntryEntity.STATUS_FAILED, activeBatchId = null)
    }
    val cleaned = published || try {
        when (entry.targetType) {
            "novel" -> clearNovelCheckpoint(filesDir, entry.targetId, entry.format, entry.scopeKey)
            "illust" -> {
                val dir = File(filesDir, "Downloads/pixiv_${entry.targetId}")
                (entry.localPath.isNullOrBlank() || entry.localPath == dir.path) && deleteTree(filesDir, dir)
            }
            else -> false
        }
    } catch (_: Exception) {
        false
    }
    return when {
        published || entry.hasPublishedNovel ->
            entry.copy(status = DownloadEntryEntity.STATUS_DONE, progress = 100, activeBatchId = null)
        !cleaned -> entry.copy(status = DownloadEntryEntity.STATUS_FAILED, activeBatchId = null)
        else -> null
    }
}
