package com.pixiv.reader.core.network.download

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.format.imageMimeTypeForExtension
import com.pixiv.reader.core.common.format.inferImageExtension
import com.pixiv.reader.core.common.format.renderIllustAuthorFolder
import com.pixiv.reader.core.common.format.renderIllustFileName
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 将已落盘的插画原图按用户命名模板与「按画师分目录」偏好同步导出到系统相册目录：
 * - Android 10+ 写入 MediaStore `Pictures/PixivReader[/画师名_ID]/`，同名覆盖避免生成 `(1)` 重复副本；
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
    ) = withContext(Dispatchers.IO) {
        if (!sourceFile.isFile || sourceFile.length() <= 0L) return@withContext
        val ext = inferImageExtension(sourceUrl)
        val mimeType = imageMimeTypeForExtension(ext)
        val fileName = renderIllustFileName(
            template = config.fileNameTemplate,
            title = illust.title.orEmpty(),
            author = illust.user?.name,
            authorId = illust.user?.id,
            id = illust.id,
            pageIndex = pageIndex,
            pageCount = pageCount,
            publishDate = illust.create_date,
            favoriteCount = illust.total_bookmarks,
            extension = ext,
        )
        val authorSubDir = if (config.folderByAuthor) {
            renderIllustAuthorFolder(illust.user?.name, illust.user?.id)
        } else {
            null
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exportToMediaStore(sourceFile, fileName, mimeType, authorSubDir)
            } else {
                exportToAppDir(sourceFile, fileName, authorSubDir)
            }
        }.onFailure { e ->
            Log.w(TAG, "导出插画到相册失败: illust=${illust.id}, page=$pageIndex", e)
        }
    }

    /** 将导出的动图（GIF/MP4）同步写入系统相册（Pictures/PixivReader 或 Movies/PixivReader）。 */
    suspend fun exportUgoira(
        sourceFile: File,
        illust: Illust?,
        illustId: Long,
        extension: String,
        mimeType: String,
        config: IllustDownloadConfig,
    ) = withContext(Dispatchers.IO) {
        if (!sourceFile.isFile || sourceFile.length() <= 0L) return@withContext
        val fileName = if (illust != null) {
            renderIllustFileName(
                template = config.fileNameTemplate,
                title = illust.title.orEmpty(),
                author = illust.user?.name,
                authorId = illust.user?.id,
                id = illust.id,
                pageIndex = 0,
                pageCount = 1,
                publishDate = illust.create_date,
                favoriteCount = illust.total_bookmarks,
                extension = extension,
            )
        } else {
            "ugoira_$illustId.$extension"
        }
        val authorSubDir = if (config.folderByAuthor && illust != null) {
            renderIllustAuthorFolder(illust.user?.name, illust.user?.id)
        } else {
            null
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val isVideo = mimeType.startsWith("video/")
                exportMediaToMediaStore(
                    sourceFile = sourceFile,
                    fileName = fileName,
                    mimeType = mimeType,
                    authorSubDir = authorSubDir,
                    isVideo = isVideo,
                )
            } else {
                exportToAppDir(sourceFile, fileName, authorSubDir)
            }
        }.onFailure { e ->
            Log.w(TAG, "导出动图到相册失败: illust=$illustId, ext=$extension", e)
        }
    }

    private fun exportToMediaStore(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        authorSubDir: String?,
    ) = exportMediaToMediaStore(sourceFile, fileName, mimeType, authorSubDir, isVideo = false)

    private fun exportMediaToMediaStore(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        authorSubDir: String?,
        isVideo: Boolean,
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
        // 同路径同名重下时先清旧记录，避免 MediaStore 自动重命名为 xxx (1)
        runCatching {
            resolver.delete(
                contentUri,
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(relativePath, fileName),
            )
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(contentUri, values) ?: return
        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error("openOutputStream returned null for $uri")
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun exportToAppDir(
        sourceFile: File,
        fileName: String,
        authorSubDir: String?,
    ) {
        val baseDir = File(context.filesDir, "Downloads/illusts")
        val targetDir = if (authorSubDir != null) File(baseDir, authorSubDir) else baseDir
        targetDir.mkdirs()
        val targetFile = File(targetDir, fileName)
        sourceFile.copyTo(targetFile, overwrite = true)
    }

    private companion object {
        const val TAG = "IllustGalleryExporter"
        const val ROOT_FOLDER = "PixivReader"
    }
}
