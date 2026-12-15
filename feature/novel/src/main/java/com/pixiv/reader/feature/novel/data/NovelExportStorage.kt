package com.pixiv.reader.feature.novel.data

import android.content.ContentValues
import android.content.Context
import android.util.Log
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.SafExportPermissionException
import com.pixiv.reader.feature.novel.R
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first

internal inline fun <T> publishMediaStoreEntry(
    publish: () -> T,
    rollback: () -> Unit,
): T = try {
    publish()
} catch (e: Exception) {
    runCatching(rollback)
    throw e
}

internal fun writePrivateExport(dir: File, name: String, id: Long, bytes: ByteArray): File =
    writePrivateExport(dir, name, id) { it.write(bytes) }

private inline fun writePrivateExport(dir: File, name: String, id: Long, write: (OutputStream) -> Unit): File {
    var file = File(dir, name)
    var suffix = 0
    while (!file.createNewFile()) {
        val extra = if (suffix == 0) "_$id" else "_${id}_$suffix"
        file = File(dir, name.substringBeforeLast('.') + extra + "." + name.substringAfterLast('.'))
        suffix++
    }
    try {
        file.outputStream().use(write)
        return file
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

internal fun cleanupReplacedMediaStoreEntry(
    oldPath: String?,
    newPath: String,
    delete: (String) -> Int,
): Boolean {
    val replaced = oldPath?.takeIf {
        it.startsWith("content://media/") && newPath.startsWith("content://media/") && it != newPath
    } ?: return true
    return runCatching { delete(replaced) > 0 }.getOrDefault(false)
}

internal class NovelExportStorage(
    private val context: Context,
    private val userPreferences: UserPreferences,
) {
    private val exportDir: File
        get() = File(context.filesDir, "Downloads/novels").apply { mkdirs() }

    fun cleanupReplaced(existingOwnPath: String?, localPath: String) {
        if (!cleanupReplacedMediaStoreEntry(existingOwnPath, localPath) { oldPath ->
                context.contentResolver.delete(oldPath.toUri(), null, null)
            }) {
            Log.w(TAG, "清理旧 MediaStore 导出失败 oldPath=$existingOwnPath newPath=$localPath")
        }
        runCatching {
            if (existingOwnPath != null && existingOwnPath != localPath) {
                if (existingOwnPath.startsWith("content://") && localPath.startsWith("content://") &&
                    existingOwnPath.toUri().pathSegments.firstOrNull() == "tree" &&
                    existingOwnPath.substringBefore("/document/") == localPath.substringBefore("/document/")
                ) {
                    DocumentFile.fromSingleUri(context, existingOwnPath.toUri())?.delete()
                } else if (!existingOwnPath.startsWith("content://") && !localPath.startsWith("content://")) {
                    val old = File(existingOwnPath).canonicalFile
                    if (old.parentFile == exportDir.canonicalFile && old != File(localPath).canonicalFile) old.delete()
                }
            }
        }.onFailure { Log.w(TAG, "清理旧小说导出失败", it) }
    }

    suspend fun writeExportFile(
        fileName: String,
        mime: String,
        bytes: ByteArray,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        return writeExportFile(fileName, mime, novelId, existingOwnPath, bytes.size.toLong()) { it.write(bytes) }
    }

    suspend fun writeExportFile(
        fileName: String,
        mime: String,
        staged: File,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        val jobContext = currentCoroutineContext()
        val expected = staged.length()
        check(expected > 0L) { context.getString(R.string.novel_export_write_failed) }
        return writeExportFile(fileName, mime, novelId, existingOwnPath, expected) { output ->
            val copied = staged.inputStream().use { input ->
                input.copyForExport(jobContext) { buffer, count -> output.write(buffer, 0, count) }
            }
            check(copied == expected) { context.getString(R.string.novel_export_write_failed) }
        }
    }

    private suspend fun writeExportFile(
        fileName: String,
        mime: String,
        novelId: Long,
        existingOwnPath: String?,
        size: Long,
        write: (OutputStream) -> Unit,
    ): String {
        Log.d(TAG, "writeExportFile 开始 fileName=$fileName mime=$mime size=$size bytes")
        val dirUri = userPreferences.novelExportDir.first()
        if (dirUri.isBlank()) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Log.d(
                    TAG,
                    "writeExportFile 目标=MediaStore(Download/PixivReader) sdk=${Build.VERSION.SDK_INT}"
                )
                writeToMediaStore(fileName, mime, size, write)
            } else {
                writePrivateExport(exportDir, fileName, novelId, write).path
            }
        }
        Log.d(TAG, "writeExportFile 目标=SAF树 dirUri=$dirUri")
        val tree = try {
            DocumentFile.fromTreeUri(context, dirUri.toUri())
        } catch (e: SecurityException) {
            throw SafExportPermissionException(context.getString(R.string.novel_export_dir_unavailable), e)
        }
        if (tree == null || !tree.exists() || !tree.canWrite()) {
            throw SafExportPermissionException(context.getString(R.string.novel_export_dir_unavailable))
        }
        // 旧文档在新文件发布并写入索引后才允许清理。
        val finalName = if (tree.findFile(fileName) == null) fileName else disambiguateFileName(fileName, novelId)
        val availableName = if (tree.findFile(finalName) == null) finalName else disambiguateFileName(finalName, System.currentTimeMillis())
        val doc = try {
            tree.createFile(mime, availableName)
        } catch (e: SecurityException) {
            throw SafExportPermissionException(context.getString(R.string.novel_export_create_failed), e)
        } ?: error(context.getString(R.string.novel_export_create_failed))
        check(doc.uri.toString() != existingOwnPath) { context.getString(R.string.novel_export_create_failed) }
        try {
            context.contentResolver.openOutputStream(doc.uri)?.use(write)
                ?: error(context.getString(R.string.novel_export_write_failed))
        } catch (e: SecurityException) {
            runCatching { doc.delete() }
            throw SafExportPermissionException(context.getString(R.string.novel_export_write_failed), e)
        } catch (e: Exception) {
            runCatching { doc.delete() }
            throw e
        }
        Log.d(TAG, "writeExportFile SAF写入完成 uri=${doc.uri}")
        return doc.uri.toString()
    }

    fun readReusableCommittedPath(marker: File): String? {
        if (!marker.exists()) return null
        val path = runCatching { marker.readText(Charsets.UTF_8).trim() }.getOrNull()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val readable = if (path.startsWith("content://")) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(path.toUri(), "r")?.use { it.length != 0L } == true
            }.getOrDefault(false)
        } else {
            val f = File(path)
            f.exists() && f.length() > 0L
        }
        return if (readable) path else null
    }

    private fun disambiguateFileName(fileName: String, novelId: Long): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) {
            "${fileName.substring(0, dot)}_$novelId${fileName.substring(dot)}"
        } else {
            "${fileName}_$novelId"
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToMediaStore(
        fileName: String,
        mime: String,
        size: Long,
        write: (OutputStream) -> Unit,
    ): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/PixivReader"
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error(context.getString(R.string.novel_export_create_failed))
        Log.d(TAG, "writeToMediaStore 占位条目插入成功 uri=$uri")
        return publishMediaStoreEntry(
            publish = {
                resolver.openOutputStream(uri)?.use(write)
                    ?: error(context.getString(R.string.novel_export_write_failed))
                Log.d(TAG, "writeToMediaStore 写入完成 size=$size bytes")
                val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                val updated = resolver.update(uri, published, null, null)
                check(updated > 0) { context.getString(R.string.novel_export_write_failed) }
                Log.d(TAG, "writeToMediaStore IS_PENDING 置 0 完成 updated=$updated uri=$uri")
                uri.toString()
            },
            rollback = { resolver.delete(uri, null, null) },
        )
    }

    private companion object {
        const val TAG = "NovelExportStorage"
    }
}
