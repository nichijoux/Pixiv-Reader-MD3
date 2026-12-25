package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.ExportImage
import com.pixiv.reader.core.novel.export.writeEntry
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelBlock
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
    fun combined() = if (series != null) combineChapters(chapters.map { it.first.title to it.second })
        else chapters.single().second
    if (format == "pixiv" || format == "txt") {
        val text = if (format == "pixiv") NovelDocumentCodec.encode(combined()) else buildTxt(chapters, series)
        val payload = text.toByteArray()
        if (format == "pixiv") require(payload.size <= 32 * 1024 * 1024)
        target.write(payload)
        return
    }
    var budget = 80 * 1024 * 1024
    val images = mutableListOf<ExportImage?>()
    for ((chapterIndex, pair) in chapters.withIndex()) {
        pair.second.blocks.filterIsInstance<NovelBlock.Image>().mapIndexedTo(images) { index, image ->
            context.ensureActive()
            if (budget <= 0 || !image.url.startsWith("https://")) return@mapIndexedTo null
            try {
                val bytes = media.read(image.url, minOf(24 * 1024 * 1024, budget))
                budget -= bytes.size
                val dimensions = imageDimensions(bytes) ?: return@mapIndexedTo null
                if (dimensions.first.toLong() * dimensions.second > 48_000_000L) return@mapIndexedTo null
                val mime = mimeFromUrl(image.url)
                val ext = mime.substringAfterLast('/')
                val name = if (format == "epub") "img_${chapterIndex}_$index.$ext" else "image${images.size + 1}.$ext"
                ExportImage(name, bytes, mime, dimensions.first, dimensions.second)
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                // 插图不可用不应让整章导出失败，保留空槽以免后续图片错位。
                null
            }
        }
    }
    when (format) {
        "md" -> target.write(buildMarkdown(chapters, series, images).toByteArray())
        "docx" -> writeDocx(target, chapters, series, images)
        "pdf" -> writePdf(work, Book(work.title, work.creator.name, combined()), images, target) { context.ensureActive() }
        "epub" -> {
            val css = requireNotNull(ExportImage::class.java.getResourceAsStream("/epub/Main.css"))
                .bufferedReader().use { it.readText() }
            writeEpub(target, chapters, series, css) { zip ->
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
