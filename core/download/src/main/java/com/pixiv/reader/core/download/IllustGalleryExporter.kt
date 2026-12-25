package com.pixiv.reader.core.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.download.completeFile
import com.pixiv.reader.core.common.download.publicationName
import com.pixiv.reader.core.common.format.imageMimeTypeForExtension
import com.pixiv.reader.core.common.format.inferImageExtension
import com.pixiv.reader.core.common.format.renderIllustAuthorFolder
import com.pixiv.reader.core.common.format.renderIllustFileName
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 将已落盘的插画原图按用户命名模板与「按画师分目录」偏好同步导出到系统相册目录：
 * - Android 10+ 写入 MediaStore `Pictures/PixivReader[/画师名_ID]/`，同名冲突由系统分配新名称；
 * - Android 8–9 写入应用私有目录 `filesDir/Downloads/illusts[/画师名_ID]/`。
 */
@Singleton
class IllustGalleryExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    suspend fun exportPage(
        sourceFile: File,
        illust: Illust,
        pageIndex: Int,
        pageCount: Int,
        sourceUrl: String,
        config: IllustDownloadConfig,
    ) {
        val ext = inferImageExtension(sourceUrl)
        exportMedia(
            sourceFile = sourceFile,
            illust = illust,
            pageIndex = pageIndex,
            pageCount = pageCount,
            extension = ext,
            mimeType = imageMimeTypeForExtension(ext),
            fallbackFileName = null,
            config = config,
        )
    }

    /** 将导出的动图（GIF/MP4）同步写入系统相册（Pictures/PixivReader 或 Movies/PixivReader）。 */
    suspend fun exportUgoira(
        sourceFile: File,
        illust: Illust?,
        illustId: Long,
        extension: String,
        mimeType: String,
        config: IllustDownloadConfig,
    ) = exportMedia(
        sourceFile = sourceFile,
        illust = illust,
        pageIndex = 0,
        pageCount = 1,
        extension = extension,
        mimeType = mimeType,
        fallbackFileName = "ugoira_$illustId.$extension",
        config = config,
    )

    private suspend fun exportMedia(
        sourceFile: File,
        illust: Illust?,
        pageIndex: Int,
        pageCount: Int,
        extension: String,
        mimeType: String,
        fallbackFileName: String?,
        config: IllustDownloadConfig,
    ) = withContext(Dispatchers.IO) {
        val jobContext = coroutineContext
        val active = { ensureDownloadActive(jobContext) }
        active()
        check(sourceFile.isFile && completeFile(sourceFile.length())) { "Gallery export source is missing or empty" }
        val fileName = if (illust != null) {
            renderIllustFileName(
                template = config.fileNameTemplate,
                title = illust.title.orEmpty(),
                author = illust.user?.name,
                authorId = illust.user?.id,
                id = illust.id,
                pageIndex = pageIndex,
                pageCount = pageCount,
                publishDate = illust.create_date,
                favoriteCount = illust.total_bookmarks,
                extension = extension,
            )
        } else {
            checkNotNull(fallbackFileName)
        }
        val authorSubDir = if (config.folderByAuthor && illust != null) {
            renderIllustAuthorFolder(illust.user?.name, illust.user?.id)
        } else {
            null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportMediaToMediaStore(
                sourceFile, publicationName(fileName), mimeType, authorSubDir, mimeType.startsWith("video/"), active,
            )
        } else {
            val baseDir = File(context.filesDir, "Downloads/illusts")
            val copy = exportPrivateGalleryCopy(sourceFile, authorSubDir?.let { File(baseDir, it) } ?: baseDir, fileName, active)
            val receipt = File(sourceFile.parentFile, ".${sourceFile.name}.gallery")
            writePublicationReceipt(receipt, "$fileName\n${copy.path}")
        }
    }

    internal suspend fun resumePublished(source: File): Boolean {
        val job = kotlinx.coroutines.currentCoroutineContext()
        return recover(source, null) { ensureDownloadActive(job) }
    }

    private fun recover(source: File, destination: String?, active: () -> Unit): Boolean {
        val receipt = File(source.parentFile, ".${source.name}.gallery")
        if (!source.isFile || !completeFile(source.length()) || !receipt.isFile) return false
        val previous = receipt.readLines()
        if (previous.size != 2 || (destination != null && destination != previous[0])) return false
        active()
        if (previous[1].startsWith("content://media/") && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = Uri.parse(previous[1])
            val resolver = context.contentResolver
            if (!sameGalleryContent(source, active) { resolver.openInputStream(uri) }) return false
            resolver.finishPublication(uri, active, recovered = true)
            return true
        }
        val exported = File(previous[1])
        return exported.inside(File(context.filesDir, "Downloads/illusts")) &&
            exported.isFile && sameGalleryContent(source, active) { exported.inputStream() }
    }

    private fun exportMediaToMediaStore(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        authorSubDir: String?,
        isVideo: Boolean,
        active: () -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val baseDirectory = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val contentUri = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val relativePath = if (authorSubDir != null) {
            "$baseDirectory/$ROOT_FOLDER/$authorSubDir/"
        } else {
            "$baseDirectory/$ROOT_FOLDER/"
        }
        val resolver = context.contentResolver
        // 以每页/动图独立的私有源文件为回执归属，不能凭模板渲染出的同名删除用户已有副本。
        val receipt = File(sourceFile.parentFile, ".${sourceFile.name}.gallery")
        val destination = relativePath + fileName
        if (recover(sourceFile, destination, active)) return
        active()

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        publishGalleryCopy(
            create = { resolver.insert(contentUri, values) },
            write = { pending ->
                writeGalleryCopy(sourceFile, resolver.openOutputStream(pending), active)
                resolver.checkPublishedSize(pending, sourceFile.length())
                // 先记已写完的 URI。若发布后未及回写 Room，重跑只复核内容和待发布标记。
                writePublicationReceipt(receipt, "$destination\n$pending")
            },
            publish = { pending -> resolver.finishPublication(pending, active) },
            discard = { pending -> resolver.delete(pending, "${MediaStore.MediaColumns.IS_PENDING}=1", null) },
        )
    }

    private companion object {
        const val ROOT_FOLDER = "PixivReader"
    }
}

internal fun <T : Any> publishGalleryCopy(
    create: () -> T?,
    write: (T) -> Unit,
    publish: (T) -> Int,
    discard: (T) -> Unit,
): T {
    val pending = checkNotNull(create()) { "Cannot create pending gallery entry" }
    try {
        write(pending)
        check(publish(pending) == 1) { "Cannot publish gallery entry" }
        return pending
    } catch (e: Exception) {
        runCatching { discard(pending) }
        throw e
    }
}

private fun writeGalleryCopy(source: File, stream: OutputStream?, active: () -> Unit) {
    checkNotNull(stream).use { output ->
        val expected = source.length()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var copied = 0L
        source.inputStream().use { input ->
            while (true) {
                active()
                val count = input.read(buffer)
                if (count < 0) break
                active()
                output.write(buffer, 0, count)
                copied += count
            }
        }
        check(completeFile(copied, expected)) { "Incomplete gallery copy" }
    }
    active()
}

private inline fun sameGalleryContent(source: File, active: () -> Unit, open: () -> InputStream?): Boolean {
    return try {
        DataInputStream(open() ?: return false).use { previous ->
            source.inputStream().use { input ->
                val a = ByteArray(DEFAULT_BUFFER_SIZE)
                val b = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    active()
                    val count = input.read(a)
                    if (count < 0) break
                    previous.readFully(b, 0, count)
                    if (!a.contentEquals(b)) return false
                }
                previous.read() == -1
            }
        }
    } catch (_: java.io.FileNotFoundException) {
        false
    } catch (_: java.io.EOFException) {
        false
    }
}

internal fun exportPrivateGalleryCopy(source: File, directory: File, fileName: String, active: () -> Unit = {}): File {
    check(source.isFile && completeFile(source.length()))
    directory.mkdirs()
    for (collision in 0..9999) {
        active()
        val target = File(directory, publicationName(fileName, collision))
        val stream = try {
            Files.newOutputStream(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        } catch (_: FileAlreadyExistsException) {
            if (target.isFile && target.length() == source.length() &&
                sameGalleryContent(source, active) { target.inputStream() }
            ) return target
            continue
        }
        try {
            writeGalleryCopy(source, stream, active)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return target
    }
    error("No free filename")
}
