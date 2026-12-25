package com.pixiv.reader.feature.novel.data

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.download.ensureDownloadActive
import com.pixiv.reader.core.novel.export.EpubImageRef
import com.pixiv.reader.core.novel.export.EpubImageSource
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.ExportChapter
import com.pixiv.reader.core.novel.export.ExportImage
import com.pixiv.reader.core.novel.export.writeDocx
import com.pixiv.reader.core.novel.export.writeEpub
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.util.htmlToPlainText
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun List<Pair<Novel, NovelDocument>>.exportBook(seriesTitle: String?): ExportBook {
    val first = first().first
    return ExportBook(
        first.id, first.user?.name.orEmpty(), first.caption?.let(::htmlToPlainText).orEmpty(),
        map { (novel, document) -> ExportChapter(novel.title.orEmpty(), document) },
        seriesTitle,
        // Android 单本也可能带系列元数据，纯文本仍以首章为书名。
        textTitle = first.title.orEmpty(),
        includeChapterTitles = size > 1,
    )
}

internal suspend fun <T> withStagedDocx(
    directory: File,
    book: ExportBook,
    images: List<ExportImage?>,
    publish: suspend (File) -> T,
): T {
    val jobContext = currentCoroutineContext()
    jobContext.ensureActive()
    val staged = File(directory, ".docx.part")
    try {
        book.writeDocx(staged.outputStream().buffered(), images) { jobContext.ensureActive() }
        jobContext.ensureActive()
        return publish(staged)
    } finally {
        staged.delete()
    }
}

internal suspend fun <T> withStagedEpub(
    directory: File,
    book: ExportBook,
    images: List<EpubImageSource>,
    css: String,
    downloadImage: suspend (String, OutputStream) -> Boolean,
    publish: suspend (File) -> T,
): T {
    val jobContext = currentCoroutineContext()
    jobContext.ensureActive()
    // 目录已经按导出任务隔离。固定临时路径可复用进程异常退出留下的文件。
    val staged = File(directory, ".epub.part")
    val scratch = File(directory, ".epub-image.part")
    try {
        book.writeEpub(staged.outputStream().buffered(), css, { jobContext.ensureActive() }) { zip ->
            val included = ArrayList<EpubImageRef>(images.size)
            for ((url, image) in images) {
                jobContext.ensureActive()
                // 未下载完成的图不能先进入 ZIP，否则失败后无法撤销该条目。
                val available = scratch.outputStream().buffered().use { downloadImage(url, it) }
                if (!available || scratch.length() <= 0L) continue
                zip.putNextEntry(ZipEntry("OEBPS/Images/${image.name}"))
                scratch.inputStream().use { input ->
                    input.copyForExport(jobContext) { buffer, count -> zip.write(buffer, 0, count) }
                }
                zip.closeEntry()
                included += image
            }
            jobContext.ensureActive()
            included
        }
        scratch.delete()
        jobContext.ensureActive()
        return publish(staged)
    } finally {
        scratch.delete()
        staged.delete()
    }
}

internal inline fun InputStream.copyForExport(
    jobContext: CoroutineContext,
    write: (ByteArray, Int) -> Unit,
): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        ensureDownloadActive(jobContext)
        val count = read(buffer)
        ensureDownloadActive(jobContext)
        if (count < 0) return total
        write(buffer, count)
        total += count
    }
}
