package com.pixiv.reader.feature.reader.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class OpenDocument(val title: String?, val document: NovelDocument)

private const val TEXT_LIMIT = 8L * 1024 * 1024
private const val EPUB_LIMIT = 64L * 1024 * 1024
private const val EPUB_TEXT_LIMIT = 16L * 1024 * 1024

internal fun decodeDocumentText(raw: ByteArray): String {
    // 两种编码都严格解码，避免损坏的末尾字节被替换为乱码并写入阅读进度。
    val text = try {
        raw.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        Charset.forName("GB18030").newDecoder().decode(ByteBuffer.wrap(raw)).toString()
    }
    return text.removePrefix("\uFEFF")
}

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
                        val text = decodeDocumentText(bytes.toByteArray())
                        require('\u0000' !in text && text.count { it == '\n' } <= 150_000)
                        currentCoroutineContext().ensureActive()
                        if (format == ExportFormat.MARKDOWN) MarkdownNovelParser.parse(text, imagesAsText = true)
                        else TxtNovelParser.parse(text)
                    }
                    else -> null
                }
            } ?: return@withContext null
            currentCoroutineContext().ensureActive()
            if (document.blocks.isEmpty()) return@withContext null
            OpenDocument(name?.take(256)?.takeIf { it.isNotBlank() }, document)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
