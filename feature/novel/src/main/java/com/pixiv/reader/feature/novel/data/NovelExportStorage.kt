package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.novel.export.copyForExport
import android.content.ContentValues
import android.content.Context
import android.util.Log
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.pixiv.reader.core.common.download.completeFile
import com.pixiv.reader.core.common.download.publicationName
import com.pixiv.reader.core.common.download.publishAvailable
import com.pixiv.reader.core.download.publishedFile
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.checkPublishedSize
import com.pixiv.reader.core.download.ensureDownloadActive
import com.pixiv.reader.core.download.finishPublication
import com.pixiv.reader.core.download.writePublicationReceipt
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

internal inline fun writePrivateExport(
    dir: File,
    name: String,
    id: Long,
    record: (File) -> Unit = {},
    write: (OutputStream) -> Unit,
): File {
    return publishAvailable(name, id) { candidate ->
        val file = File(dir, candidate)
        if (!file.createNewFile()) return@publishAvailable null
        try {
            file.outputStream().use(write)
            check(completeFile(file.length()))
            record(file)
            file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    } ?: error("No free filename")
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
        marker: File,
    ): String {
        return writeExportFile(fileName, mime, novelId, existingOwnPath, marker, bytes.size.toLong()) { it.write(bytes) }
    }

    suspend fun writeExportFile(
        fileName: String,
        mime: String,
        staged: File,
        novelId: Long,
        existingOwnPath: String?,
        marker: File,
    ): String {
        val jobContext = currentCoroutineContext()
        val expected = staged.length()
        check(expected > 0L) { context.getString(R.string.novel_export_write_failed) }
        return writeExportFile(fileName, mime, novelId, existingOwnPath, marker, expected) { output ->
            val copied = staged.inputStream().use { input ->
                input.copyForExport(output) { ensureDownloadActive(jobContext) }
            }
            check(copied == expected) { context.getString(R.string.novel_export_write_failed) }
        }
    }

    private suspend fun writeExportFile(
        fileName: String,
        mime: String,
        novelId: Long,
        existingOwnPath: String?,
        marker: File,
        size: Long,
        write: (OutputStream) -> Unit,
    ): String {
        require(completeFile(size))
        val job = currentCoroutineContext()
        val active = { ensureDownloadActive(job) }
        fun record(path: String) {
            active()
            writePublicationReceipt(marker, path)
        }
        active()
        val dirUri = userPreferences.novelExportDir.first()
        if (dirUri.isBlank()) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Log.d(
                    TAG,
                    "writeExportFile 目标=MediaStore(Download/PixivReader) sdk=${Build.VERSION.SDK_INT}"
                )
                writeToMediaStore(publicationName(fileName), mime, size, active, ::record, write)
            } else {
                writePrivateExport(exportDir, fileName, novelId, { record(it.path) }, write).path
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
        val existing = tree.listFiles()
        val names = existing.mapNotNullTo(hashSetOf()) { it.name }
        val availableName = publishAvailable(fileName, novelId) { it.takeUnless(names::contains) }
            ?: error(context.getString(R.string.novel_export_create_failed))
        active()
        val doc = try {
            tree.createFile(mime, availableName)
        } catch (e: SecurityException) {
            throw SafExportPermissionException(context.getString(R.string.novel_export_create_failed), e)
        } ?: error(context.getString(R.string.novel_export_create_failed))
        check(doc.uri.toString() != existingOwnPath && existing.none { it.uri == doc.uri }) {
            context.getString(R.string.novel_export_create_failed)
        }
        try {
            context.contentResolver.openOutputStream(doc.uri)?.use(write)
                ?: error(context.getString(R.string.novel_export_write_failed))
            context.contentResolver.checkPublishedSize(doc.uri, size)
            record(doc.uri.toString())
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

    suspend fun readReusableCommittedPath(marker: File): String? {
        if (!marker.isFile) return null
        val path = marker.readText().trim().takeIf { it.isNotEmpty() } ?: return null
        if (!path.startsWith("content://")) {
            return path.takeIf { publishedFile(File(it).toPath()) }
        }
        val uri = path.toUri()
        val resolver = context.contentResolver
        val size = try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        } catch (_: java.io.FileNotFoundException) {
            return null
        }
        if (size == 0L) return null
        check(size != null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.authority == MediaStore.AUTHORITY) {
            val job = currentCoroutineContext()
            resolver.finishPublication(uri, { ensureDownloadActive(job) }, recovered = true)
        }
        return path
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToMediaStore(
        fileName: String,
        mime: String,
        size: Long,
        active: () -> Unit,
        record: (String) -> Unit,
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
                resolver.checkPublishedSize(uri, size)
                record(uri.toString())
                resolver.finishPublication(uri, active)
                uri.toString()
            },
            rollback = { resolver.delete(uri, "${MediaStore.Downloads.IS_PENDING}=1", null) },
        )
    }

    private companion object {
        const val TAG = "NovelExportStorage"
    }
}
