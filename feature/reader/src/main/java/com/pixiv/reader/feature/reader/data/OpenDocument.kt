package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.novel.parser.documentFormat
import com.pixiv.reader.core.novel.parser.readSelectedDocument
import com.pixiv.reader.core.novel.parser.copyDocumentTo
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import androidx.core.net.toUri
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadFileRef
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.novel.model.NovelDocument
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class OpenDocument(val title: String?, val document: NovelDocument, val downloadFormat: ExportFormat?)

private const val TEXT_LIMIT = 8L * 1024 * 1024
private const val EPUB_LIMIT = 64L * 1024 * 1024
private const val EPUB_TEXT_LIMIT = 16L * 1024 * 1024

internal fun Context.cacheEpub(uri: Uri, limit: Long, checkActive: () -> Unit): File {
    val copy = File.createTempFile("open_reader_", ".epub", cacheDir)
    try {
        requireNotNull(contentResolver.openInputStream(uri)).use { input ->
            copy.outputStream().use { input.copyDocumentTo(it, limit, checkActive) }
        }
        return copy
    } catch (error: Throwable) {
        copy.delete()
        throw error
    }
}

/** 只使用本次系统选择器授予的读取权限；不持久化 URI、不创建下载记录、不修改原件。 */
internal suspend fun openDocument(context: Context, rawUri: String): OpenDocument? =
    withContext(Dispatchers.IO) {
        val uri = rawUri.toUri()
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank()) return@withContext null
        val resolver = context.contentResolver
        try {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            val format = documentFormat(name, resolver.getType(uri)) ?: return@withContext null
            var compatible = true
            var temporary: File? = null
            val check = { ensureActive() }
            val document = try {
                readSelectedDocument(
                    format, TEXT_LIMIT, check, input = { requireNotNull(resolver.openInputStream(uri)) },
                    epub = { context.cacheEpub(uri, EPUB_LIMIT, check).also { temporary = it } },
                    epubTextLimit = EPUB_TEXT_LIMIT, maxLines = 150_000, onAdjusted = { compatible = false },
                )
            } finally {
                temporary?.delete()
            } ?: return@withContext null
            OpenDocument(name?.take(256)?.takeIf { it.isNotBlank() }, document, format.takeIf { compatible })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

// 仅识别系统确认的同一文档。SAF 的树 URI 和单文档 URI 可不同，跨提供方的别名还须核对文件句柄。
internal suspend fun DownloadEntryDao.selectedBook(
    context: Context,
    rawUri: String,
    format: ExportFormat?,
): DownloadFileRef? = withContext(Dispatchers.IO) {
    if (format == null) return@withContext null
    val uri = rawUri.toUri()
    val paths = mutableListOf(rawUri)
    val documentId = if (DocumentsContract.isDocumentUri(context, uri)) {
        runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
    } else null
    if (documentId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val media = runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
        val id = media?.lastPathSegment?.toLongOrNull()
        if (id != null && id > 0 && media.authority == MediaStore.AUTHORITY) {
            paths += media.toString()
            paths += ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id).toString()
        }
    }
    val suffix = documentId?.let { "/document/" + Uri.encode(it) }.orEmpty()
    fun stat(path: Uri) = runCatching {
        context.contentResolver.openFileDescriptor(path, "r")?.use { Os.fstat(it.fileDescriptor) }
    }.getOrNull()
    publishedBooks(format.value, paths, suffix).filter { row ->
        val path = row.localPath ?: return@filter false
        if (path == rawUri) return@filter true
        val recorded = path.toUri()
        if (recorded.scheme != ContentResolver.SCHEME_CONTENT) return@filter false
        if (documentId != null && recorded.authority == uri.authority &&
            runCatching { DocumentsContract.getDocumentId(recorded) }.getOrNull() == documentId
        ) return@filter true
        if (path !in paths) return@filter false
        val picked = stat(uri) ?: return@filter false
        val published = stat(recorded) ?: return@filter false
        picked.st_ino != 0L && picked.st_dev == published.st_dev && picked.st_ino == published.st_ino
    }.singleOrNull()
}
