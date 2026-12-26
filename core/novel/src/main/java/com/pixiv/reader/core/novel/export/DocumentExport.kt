package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.common.download.completeFile
import com.pixiv.reader.shared.MediaSource
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.*
import java.util.zip.ZipEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 只在容器封口且所属任务仍有效时交给宿主发布。章节断点独立于可丢弃的输出文件。
suspend fun <T> stageExport(
    file: File,
    checkOwner: () -> Unit = {},
    keepOnFailure: Boolean = false,
    write: suspend (OutputStream) -> Unit,
    publish: suspend (File) -> T,
): T {
    val context = currentCoroutineContext()
    val path = file.toPath()
    context.ensureActive()
    checkOwner()
    var published = false
    val target = Files.newOutputStream(path, WRITE, CREATE, TRUNCATE_EXISTING, NOFOLLOW_LINKS)
    try {
        target.buffered().use { write(it) }
        context.ensureActive()
        checkOwner()
        check(Files.isRegularFile(path, NOFOLLOW_LINKS) && completeFile(Files.size(path)))
        return publish(file).also { published = true }
    } finally {
        if (!keepOnFailure || published) file.delete()
    }
}

class ExportResources(
    private val media: MediaSource,
    val css: () -> String,
    val scratch: File? = null,
    val cover: String? = null,
    private val maxPixels: Long = Long.MAX_VALUE,
    private val maxBytes: Long = Long.MAX_VALUE,
    private val perImage: Int = Int.MAX_VALUE,
    private val jpegExtension: String = "jpg",
    private val numberMissing: Boolean = false,
) {
    suspend fun load(book: ExportBook, epub: Boolean, active: () -> Unit) =
        book.loadImages(epub, maxPixels, jpegExtension, numberMissing, maxBytes) { url, remaining ->
            active()
            if (!url.startsWith("https://")) return@loadImages null
            try {
                media.read(url, minOf(perImage, remaining))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                active()
                null
            }
        }

    // 图片缺失只占用原槽。磁盘写满必须中止导出，不能按缺图继续。
    suspend fun download(url: String, output: OutputStream): Boolean {
        return try {
            var total = 0L
            media.stream(url, 0) { buffer, count, _, _ ->
                try {
                    output.write(buffer, 0, count)
                } catch (e: IOException) {
                    throw ImageWriteException(e)
                }
                total += count
            }
            total > 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImageWriteException) {
            throw e
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            false
        }
    }

    private class ImageWriteException(cause: IOException) : IOException(cause)
}

suspend fun ExportBook.writeDocument(
    extension: String,
    target: OutputStream,
    resources: ExportResources,
    checkOwner: () -> Unit = {},
    pdf: suspend (List<ExportImage?>, OutputStream, () -> Unit) -> Unit,
) {
    val context = currentCoroutineContext()
    val active = { context.ensureActive(); checkOwner() }
    active()
    if (extension == "txt") {
        target.write(buildTxt().encodeToByteArray())
        return
    }
    val scratch = resources.scratch
    if (extension == "epub" && scratch != null) {
        val sources = buildList {
            resources.cover?.takeIf(String::isNotBlank)?.let { add(EpubImageSource(it, imageReference("cover", it))) }
            illustrations().filterNotNullTo(this)
        }
        writeStreamedEpub(target, resources.css(), scratch, sources, active, resources::download)
        return
    }
    val images = resources.load(this, extension == "epub", active)
    active()
    when (extension) {
        "md" -> target.write(buildMarkdown(images).encodeToByteArray())
        "docx" -> writeDocx(target, images, active)
        "pdf" -> pdf(images, target, active)
        "epub" -> writeEpub(target, resources.css(), active) { zip ->
            images.filterNotNull().map {
                active()
                zip.writeEntry("OEBPS/Images/${it.ref}", it.bytes)
                EpubImageRef(it.ref, it.mime)
            }
        }
        else -> throw IllegalArgumentException("Unknown format")
    }
    active()
}

suspend fun ExportBook.writeStreamedEpub(
    target: OutputStream,
    css: String,
    scratch: File,
    sources: List<EpubImageSource>,
    active: () -> Unit,
    download: suspend (String, OutputStream) -> Boolean,
) {
    // 相邻重复资源可复用已完成的临时文件，失败或半写入的资源永不进入 ZIP。
    var cached: String? = null
    try {
        writeEpub(target, css, active) { zip ->
            val included = ArrayList<EpubImageRef>(sources.size)
            for ((url, image) in sources) {
                active()
                if (url != cached) {
                    cached = null
                    val complete = scratch.outputStream().buffered().use { download(url, it) }
                    if (!complete || scratch.length() <= 0L) continue
                    cached = url
                }
                active()
                zip.putNextEntry(ZipEntry("OEBPS/Images/${image.name}"))
                scratch.inputStream().use { it.copyForExport(zip, active) }
                zip.closeEntry()
                included += image
            }
            active()
            included
        }
    } finally {
        scratch.delete()
    }
}

fun InputStream.copyForExport(output: OutputStream, active: () -> Unit): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        active()
        val count = read(buffer)
        active()
        if (count < 0) return total
        output.write(buffer, 0, count)
        total += count
    }
}
