package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.EpubImageRef
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.ExportChapter
import com.pixiv.reader.core.novel.export.buildMarkdown
import com.pixiv.reader.core.novel.export.buildTxt
import com.pixiv.reader.core.novel.export.loadImages
import com.pixiv.reader.core.novel.export.writeDocx
import com.pixiv.reader.core.novel.export.writeEpub
import com.pixiv.reader.core.novel.export.ExportImage
import com.pixiv.reader.core.novel.export.writeEntry
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.MediaSource
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.combineChapters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.OutputStream

internal suspend fun writeBook(
    work: Work,
    book: Book,
    format: String,
    target: OutputStream,
    media: MediaSource,
) {
    writeChapters(work, listOf(work to book.document), null, format, target, media)
}

internal suspend fun writeChapters(
    work: Work,
    chapters: List<Pair<Work, NovelDocument>>,
    series: String?,
    format: String,
    target: OutputStream,
    media: MediaSource,
) {
    val context = currentCoroutineContext()
    context.ensureActive()
    if (format == "pixiv") {
        val combined = if (series != null) combineChapters(chapters.map { it.first.title to it.second })
            else chapters.single().second
        val payload = NovelDocumentCodec.encode(combined).encodeToByteArray()
        require(payload.size <= 32 * 1024 * 1024)
        target.write(payload)
        return
    }
    val first = chapters.first().first
    val book = ExportBook(first.id, first.creator.name, first.caption,
        chapters.map { (chapter, document) -> ExportChapter(chapter.title, document) }, series)
    if (format == "txt") {
        target.write(book.buildTxt().encodeToByteArray())
        return
    }
    var budget = 80 * 1024 * 1024
    val images = book.loadImages(epub = format == "epub", maxPixels = 48_000_000L,
        jpegExtension = "jpeg", numberMissing = true) { url ->
        context.ensureActive()
        if (budget <= 0 || !url.startsWith("https://")) return@loadImages null
        try {
            media.read(url, minOf(24 * 1024 * 1024, budget)).also { budget -= it.size }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            context.ensureActive()
            null
        }
    }
    context.ensureActive()
    when (format) {
        "md" -> target.write(book.buildMarkdown(images).encodeToByteArray())
        "docx" -> book.writeDocx(target, images) { context.ensureActive() }
        "pdf" -> writePdf(work, book, images, target) { context.ensureActive() }
        "epub" -> {
            val css = requireNotNull(ExportImage::class.java.getResourceAsStream("/epub/Main.css"))
                .bufferedReader().use { it.readText() }
            book.writeEpub(target, css, { context.ensureActive() }) { zip ->
                images.filterNotNull().map {
                    context.ensureActive()
                    zip.writeEntry("OEBPS/Images/${it.ref}", it.bytes)
                    EpubImageRef(it.ref, it.mime)
                }
            }
        }
        else -> throw IllegalArgumentException("Unknown format")
    }
}
