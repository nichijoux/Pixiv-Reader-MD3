package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.core.novel.model.NovelDocument
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

fun documentFormat(name: String?, mime: String? = null): ExportFormat? =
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
fun InputStream.copyDocumentTo(output: OutputStream, limit: Long, checkActive: () -> Unit = {}) {
    var remaining = limit
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        checkActive()
        val count = read(buffer)
        if (count < 0) break
        remaining -= count
        require(remaining >= 0)
        output.write(buffer, 0, count)
    }
}

fun InputStream.documentBytes(limit: Long, checkActive: () -> Unit): ByteArray {
    val result = ByteArrayOutputStream()
    copyDocumentTo(result, limit, checkActive)
    return result.toByteArray()
}

fun readSelectedDocument(
    format: ExportFormat,
    textLimit: Long,
    checkActive: () -> Unit,
    input: () -> InputStream,
    epub: () -> File,
    epubTextLimit: Long = textLimit,
    maxLines: Int? = null,
    onAdjusted: (() -> Unit)? = null,
): NovelDocument? {
    checkActive()
    val document = when (format) {
        ExportFormat.EPUB -> EpubNovelParser.parse(epub(), epubTextLimit, checkActive)
        ExportFormat.TXT, ExportFormat.MARKDOWN -> parseDocumentText(
            input().use { it.documentBytes(textLimit, checkActive) }, format == ExportFormat.MARKDOWN,
            checkActive, maxLines, onAdjusted,
        )
        else -> null
    }
    checkActive()
    return document?.takeIf { it.blocks.isNotEmpty() }
}
