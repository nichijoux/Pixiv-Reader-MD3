package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.novel.parser.decodeDocumentText
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadFileRef
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class OpenDocument(val title: String?, val document: NovelDocument, val downloadFormat: ExportFormat?)

private const val TEXT_LIMIT = 8L * 1024 * 1024
private const val EPUB_LIMIT = 64L * 1024 * 1024
private const val EPUB_TEXT_LIMIT = 16L * 1024 * 1024

internal fun documentFormat(name: String?, mime: String?): ExportFormat? =
    when (name?.substringAfterLast('.', "")?.lowercase().orEmpty()) {
        "epub" -> ExportFormat.EPUB
        "txt" -> ExportFormat.TXT
        "markdown", "md" -> ExportFormat.MARKDOWN
        "" -> when (mime?.substringBefore(';')?.trim()?.lowercase()) {
            "application/epub+zip" -> ExportFormat.EPUB
            "text/plain" -> ExportFormat.TXT
            "text/markdown", "text/x-markdown" -> ExportFormat.MARKDOWN
            else -> null
        }
        else -> null
    }

// 不依赖第三方文件提供器对 SIZE 的声明；即便未知大小也限制实际读取量。
internal suspend fun InputStream.copyDocumentTo(output: OutputStream, limit: Long) {
    var remaining = limit
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = read(buffer)
        if (count < 0) break
        remaining -= count
        require(remaining >= 0)
        output.write(buffer, 0, count)
    }
}

/** 只使用本次系统选择器授予的读取权限；不持久化 URI、不创建下载记录、不修改原件。 */
internal suspend fun openDocument(context: Context, rawUri: String): OpenDocument? =
    withContext(Dispatchers.IO) {
        val uri = Uri.parse(rawUri)
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank()) return@withContext null
        val resolver = context.contentResolver
        try {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            val format = documentFormat(name, resolver.getType(uri)) ?: return@withContext null
            var compatible = true
            val document = resolver.openInputStream(uri)?.use { input ->
                when (format) {
                    ExportFormat.EPUB -> {
                        val copy = File.createTempFile("open_reader_", ".epub", context.cacheDir)
                        try {
                            copy.outputStream().use { input.copyDocumentTo(it, EPUB_LIMIT) }
                            val job = currentCoroutineContext()
                            EpubNovelParser.parse(copy, maxTextBytes = EPUB_TEXT_LIMIT) { job.ensureActive() }
                        } finally {
                            copy.delete()
                        }
                    }
                    ExportFormat.TXT, ExportFormat.MARKDOWN -> {
                        val bytes = ByteArrayOutputStream()
                        input.copyDocumentTo(bytes, TEXT_LIMIT)
                        val raw = bytes.toByteArray()
                        val text = decodeDocumentText(raw)
                        require('\u0000' !in text && text.count { it == '\n' } <= 150_000)
                        currentCoroutineContext().ensureActive()
                        // 下载页按原始 UTF-8 读取，手选文档会去 BOM、兼容旧编码并隐藏图片地址。
                        compatible = raw.decodeToString() == text
                        if (format == ExportFormat.MARKDOWN) {
                            val selected = MarkdownNovelParser.parse(text, imagesAsText = true)
                            if (compatible && "![" in text) {
                                compatible = selected.fullText == MarkdownNovelParser.parse(text).fullText
                            }
                            selected
                        } else TxtNovelParser.parse(text)
                    }
                    else -> null
                }
            } ?: return@withContext null
            currentCoroutineContext().ensureActive()
            if (document.blocks.isEmpty()) return@withContext null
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
    val uri = Uri.parse(rawUri)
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
        val recorded = Uri.parse(path)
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
