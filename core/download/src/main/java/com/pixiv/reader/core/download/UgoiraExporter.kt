package com.pixiv.reader.core.download

import com.pixiv.reader.core.network.download.UgoiraExportFormat

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.media.ANIMATION_ARCHIVE_BYTES
import com.pixiv.reader.core.common.media.EncodingFrames
import com.pixiv.reader.core.common.media.GifFrameEncoder
import com.pixiv.reader.core.common.media.Mp4FrameEncoder
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.R
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.ugoira.UgoiraFrame
import com.pixiv.reader.core.network.ugoira.UgoiraFrameExtractor
import com.pixiv.reader.core.network.ugoira.animationInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

// 旧版本直接在 zip 名下续传。原包只复制一次，重试遇到坏包时只丢弃新断点。
internal fun adoptAnimationPrefix(source: File, part: File, original: Boolean) {
    if (part.exists() || !source.isFile || source.length() !in 1..ANIMATION_ARCHIVE_BYTES.toLong() ||
        File(part.parentFile, ".${part.name}.owner").exists()) return
    if (original) Files.copy(source.toPath(), part.toPath()) else Files.move(source.toPath(), part.toPath())
}

/** 动图导出器：Range 续传帧包并导出 MP4/GIF/ZIP，全程写下载索引；MP4/GIF 同步写入系统相册并清理中间产物。 */
@Singleton
class UgoiraExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
    private val progressDownloader: ProgressDownloader,
    private val downloadEntryDao: DownloadEntryDao,
    private val illustGalleryExporter: IllustGalleryExporter,
    private val illustDownloadConfigProvider: IllustDownloadConfigProvider,
) {

    suspend fun export(
        illustId: Long,
        format: UgoiraExportFormat,
        illust: Illust?,
        failure: DownloadFailure,
    ): Result<String> = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "Downloads/ugoira_$illustId")
        val original = format == UgoiraExportFormat.ZIP
        val output = File(dir, "ugoira_$illustId.${format.format.lowercase()}")
        var dimensions = 0 to 0
        executeDownload(
            checkOwner = ::ensureDownloadActive,
            prepare = {
                require(illust == null || illust.id == illustId)
                check(dir.isDirectory || dir.mkdirs())
            },
            recover = {
                // 已发布的 MP4 不能重新编码后再比字节，封装时间不同也会生成另一份文件。
                output.path.takeIf { !original && illustGalleryExporter.resumePublished(output) }
            },
            transfer = {
                val target = if (original) File(dir, ZIP_NAME) else output
                dimensions = exportFrames(illustId, format, illust, target)
                target.path
            },
            confirm = { _, path ->
                upsert(illustId, format, DownloadEntryEntity.STATUS_DONE, 100, path, illust, dimensions, strict = true)
            },
            failed = { error ->
                Log.w(TAG, "ugoira 导出失败 illustId=$illustId format=$format", error)
                upsert(illustId, format, failure.status, illust = illust)
            },
        ).onSuccess {
            if (!original) runCatching {
                deleteTree(context.filesDir, File(dir, EXPORT_FRAMES_DIR))
                File(dir, "$MP4_SOURCE_ZIP_NAME.part").delete()
            }
        }
    }

    private suspend fun exportFrames(
        illustId: Long,
        format: UgoiraExportFormat,
        illust: Illust?,
        output: File,
    ): Pair<Int, Int> {
        val dir = requireNotNull(output.parentFile)
        val original = format == UgoiraExportFormat.ZIP
        upsert(
            illustId = illustId,
            format = format,
            status = DownloadEntryEntity.STATUS_DOWNLOADING,
            progress = 0,
            localPath = dir.path,
            illust = illust,
        )

        val meta = pixivRepository.api.getUgoiraMetadata(illustId).ugoira_metadata
            ?: error(context.getString(R.string.ugoira_error_no_metadata))
        val (zipUrl, frames) = meta.animationInfo(
            highQuality = true,
            noArchive = { context.getString(R.string.ugoira_error_no_zip) },
            noFrames = { context.getString(R.string.ugoira_error_no_frames) },
        )

        val downloadWeight = if (original) 100 else 50
        val zip = File(dir, if (original) ZIP_NAME else MP4_SOURCE_ZIP_NAME)
        val frameDir = File(dir, if (original) FRAMES_DIR else EXPORT_FRAMES_DIR).apply { mkdirs() }
        val job = currentCoroutineContext()
        fun extract(file: File) = UgoiraFrameExtractor.unzip(file, frameDir, frames) { ensureDownloadActive(job) }
        val existing = if (original && zip.isFile && File(dir, DELAYS_FILE).isFile) {
            try {
                extract(zip)
            } catch (e: CancellationException) {
                throw e
            } catch (_: java.io.IOException) {
                null
            }
        } else null
        val part = File(dir, "${zip.name}.part")
        val entries = exportAnimation(
            format, active = { ensureDownloadActive(job) }, cached = existing,
            fetch = {
                adoptAnimationPrefix(zip, part, original)
                var last = -1
                progressDownloader.download(
                    zipUrl, "ugoira_$illustId/${part.name}", ANIMATION_ARCHIVE_BYTES.toLong(),
                ) { done, total ->
                    val percent = if (total > 0) (done * downloadWeight / total).toInt() else 0
                    if (percent != last) {
                        last = percent
                        updateProgress(illustId, format, percent)
                    }
                }.getOrThrow()
            },
            discard = { it.delete() },
            unpack = ::extract,
            saveArchive = { archive, reused ->
                writeFrameDelays(dir, archive)
                ensureDownloadActive()
                if (!reused) {
                    Files.move(part.toPath(), output.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    rememberSavedFile(context.filesDir, output.path, output.path, output)
                }
            },
            encode = { archive, progress ->
                val sequence = EncodingFrames(
                    archive.size, { archive[it].delayMs },
                    dimensions = { decodeBounds(archive[it].file) },
                    decode = { BitmapFactory.decodeFile(archive[it].file.path) },
                    active = { ensureDownloadActive(job) },
                )
                val (width, height) = sequence.size
                val encoded = if (format == UgoiraExportFormat.GIF) {
                    GifFrameEncoder().encode(width, height, sequence.delays, sequence::frame, output, onProgress = progress)
                } else {
                    Mp4FrameEncoder().encode(width, height, sequence.delays, sequence::frame, output, progress)
                }
                encoded.getOrThrow()
                sequence.finish(output)
            },
            encodingStart = downloadWeight,
            report = { updateProgress(illustId, format, it) },
        )
        if (!original) {
            val config = runCatching { illustDownloadConfigProvider.current() }.getOrDefault(IllustDownloadConfig())
            illustGalleryExporter.exportUgoira(
                sourceFile = output,
                illust = illust,
                illustId = illustId,
                extension = output.extension,
                mimeType = if (format == UgoiraExportFormat.GIF) "image/gif" else "video/mp4",
                config = config,
            )
        }
        return decodeBounds(entries.first().file)
    }

    private fun writeFrameDelays(dir: File, entries: List<UgoiraFrame>) {
        val json = org.json.JSONArray().apply {
            entries.forEach { entry ->
                put(org.json.JSONObject().apply {
                    put("file", entry.file.name)
                    put("delayMs", entry.delayMs)
                })
            }
        }
        writePublicationReceipt(File(dir, DELAYS_FILE), json.toString())
    }

    private fun decodeBounds(file: File): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        return opts.outWidth to opts.outHeight
    }

    private suspend fun updateProgress(illustId: Long, format: UgoiraExportFormat, progress: Int) {
        runCatching { downloadEntryDao.updateProgress("ugoira", illustId, format.format, progress.coerceIn(0, 100)) }
    }

    private suspend fun upsert(
        illustId: Long,
        format: UgoiraExportFormat,
        status: String,
        progress: Int = 0,
        localPath: String? = null,
        illust: Illust? = null,
        widthHeight: Pair<Int, Int> = 0 to 0,
        strict: Boolean = false,
    ) {
        val action: suspend () -> Unit = {
            val existing = downloadEntryDao.get("ugoira", illustId, format.format)
            downloadEntryDao.upsert(
                DownloadEntryEntity(
                    targetId = illustId,
                    targetType = "ugoira",
                    title = illust?.title ?: existing?.title.orEmpty(),
                    coverUrl = illust?.bestCoverUrl ?: existing?.coverUrl,
                    localPath = localPath,
                    status = status,
                    progress = progress,
                    pageCount = 1,
                    width = widthHeight.first.takeIf { it > 0 } ?: existing?.width ?: 0,
                    height = widthHeight.second.takeIf { it > 0 } ?: existing?.height ?: 0,
                    format = format.format,
                    payloadJson = illust?.snapshotPayload() ?: existing?.payloadJson,
                    activeBatchId = null,
                    authorId = illust?.user?.id?.takeIf { it > 0L } ?: existing?.authorId,
                    authorName = illust?.user?.name ?: existing?.authorName,
                ),
            )
        }
        if (strict) {
            action()
        } else {
            runCatching { action() }
                .onFailure { Log.w(TAG, "写下载索引失败 illustId=$illustId status=$status", it) }
        }
    }

    private companion object {
        const val TAG = "UgoiraExporter"

        const val ZIP_NAME = "ugoira.zip"

        const val MP4_SOURCE_ZIP_NAME = "ugoira_mp4_source.zip"
        const val FRAMES_DIR = "frames"
        const val EXPORT_FRAMES_DIR = "frames_export"
        const val DELAYS_FILE = "frame_delays.json"
    }
}
