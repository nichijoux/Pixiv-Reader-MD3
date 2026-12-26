package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.ExportResources
import com.pixiv.reader.core.novel.export.writeDocument
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.ExportChapter
import com.pixiv.reader.core.novel.export.ExportImage
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.MediaSource
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.combineChapters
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
    val resources = ExportResources(
        media = media,
        css = {
            requireNotNull(ExportImage::class.java.getResourceAsStream("/epub/Main.css"))
                .bufferedReader().use { it.readText() }
        },
        maxPixels = 48_000_000L,
        jpegExtension = "jpeg",
        numberMissing = true,
        maxBytes = 80L * 1024 * 1024,
        perImage = 24 * 1024 * 1024,
    )
    book.writeDocument(format, target, resources) { images, output, active ->
        writePdf(work, book, images, output, active)
    }
}
