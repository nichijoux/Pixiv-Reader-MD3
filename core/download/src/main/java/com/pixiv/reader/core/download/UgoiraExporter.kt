package com.pixiv.reader.core.download

import com.pixiv.reader.core.network.download.UgoiraExportFormat

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.media.ANIMATION_ARCHIVE_BYTES
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_LIMIT
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_PIXELS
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
import com.pixiv.reader.core.network.ugoira.archiveUrl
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
        runCatching {
            require(illust == null || illust.id == illustId)
            ensureDownloadActive()
            val dir = File(context.filesDir, "Downloads/ugoira_$illustId").apply { mkdirs() }
            val original = format == UgoiraExportFormat.ZIP
            val output = File(dir, "ugoira_$illustId.${format.format.lowercase()}")
            // 已经进相册的 MP4 不能重新编码后再比字节，封装时间不同也会生成另一份文件。
            if (!original && illustGalleryExporter.resumePublished(output)) {
                ensureDownloadActive()
                upsert(illustId, format, DownloadEntryEntity.STATUS_DONE, 100, output.path, illust, strict = true)
                return@runCatching output.path
            }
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
            val zipUrl = meta.archiveUrl(highQuality = true)
                ?: error(context.getString(R.string.ugoira_error_no_zip))
            val frames = meta.frames.orEmpty()
            if (frames.size !in 1..ANIMATION_FRAME_LIMIT) error(context.getString(R.string.ugoira_error_no_frames))

            val downloadWeight = if (original) 100 else 50
            val zip = File(dir, if (original) ZIP_NAME else MP4_SOURCE_ZIP_NAME)
            val frameDir = File(dir, if (original) FRAMES_DIR else "frames_export").apply { mkdirs() }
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
            val entries = existing ?: run {
                ensureDownloadActive()
                adoptAnimationPrefix(zip, part, original)
                var lastWrittenPct = -1
                progressDownloader.download(zipUrl, "ugoira_$illustId/${part.name}", ANIMATION_ARCHIVE_BYTES.toLong()) { done, total ->
                    val pct = if (total > 0) (done * downloadWeight / total).toInt() else 0
                    if (pct != lastWrittenPct) {
                        lastWrittenPct = pct
                        updateProgress(illustId, format, pct)
                    }
                }.getOrThrow()
                try {
                    extract(part)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    part.delete()
                    throw e
                }
            }

            ensureDownloadActive()
            val resultPath = when (format) {
                UgoiraExportFormat.ZIP -> {
                    writeFrameDelays(dir, entries)
                    ensureDownloadActive()
                    if (existing == null) {
                        Files.move(part.toPath(), zip.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    }
                    zip.path
                }

                UgoiraExportFormat.MP4 -> encodeFrames(illustId, format, entries, dir, "mp4") { w, h, d, f, out, p ->
                    Mp4FrameEncoder().encode(width = w, height = h, delaysMs = d, frameAt = f, out = out, onProgress = p)
                }

                UgoiraExportFormat.GIF -> encodeFrames(illustId, format, entries, dir, "gif") { w, h, d, f, out, p ->
                    GifFrameEncoder().encode(width = w, height = h, delaysMs = d, frameAt = f, out = out, onProgress = p)
                }
            }

            if (!original) {
                ensureDownloadActive()
                val config = runCatching { illustDownloadConfigProvider.current() }
                    .getOrDefault(IllustDownloadConfig())
                val ext = if (format == UgoiraExportFormat.GIF) "gif" else "mp4"
                val mime = if (format == UgoiraExportFormat.GIF) "image/gif" else "video/mp4"
                illustGalleryExporter.exportUgoira(
                    sourceFile = File(resultPath),
                    illust = illust,
                    illustId = illustId,
                    extension = ext,
                    mimeType = mime,
                    config = config,
                )
            }

            ensureDownloadActive()
            upsert(
                illustId = illustId,
                format = format,
                status = DownloadEntryEntity.STATUS_DONE,
                progress = 100,
                localPath = resultPath,
                illust = illust,
                widthHeight = widthHeightOf(entries),
                strict = true,
            )
            if (!original) runCatching {
                deleteTree(context.filesDir, frameDir)
                part.delete()
            }
            resultPath
        }.onFailure { e ->
            // 取消时不落 failed，保留断点现场供续传
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "ugoira 导出失败 illustId=$illustId format=$format", e)
            // 失败仍写快照保留卡片信息，进度归零后重试走断点续传
            runCatching {
                upsert(
                    illustId = illustId,
                    format = format,
                    status = failure.status,
                    illust = illust,
                )
            }
        }
    }

    private suspend fun encodeFrames(
        illustId: Long,
        format: UgoiraExportFormat,
        entries: List<UgoiraFrame>,
        dir: File,
        ext: String,
        encode: suspend (
            width: Int,
            height: Int,
            delaysMs: IntArray,
            frameAt: (Int) -> android.graphics.Bitmap?,
            out: File,
            onProgress: suspend (Int, Int) -> Unit,
        ) -> Result<*>,
    ): String {
        val out = File(dir, "ugoira_$illustId.$ext")
        val (width, height) = decodeBounds(entries.first().file)
        val delays = IntArray(entries.size) { entries[it].delayMs }
        val last = intArrayOf(49)
        val job = currentCoroutineContext()
        encode(width, height, delays, { index ->
            ensureDownloadActive(job)
            val frame = entries[index].file
            val size = if (index == 0) width to height else decodeBounds(frame)
            require(size.first > 0 && size.second > 0 && size.first.toLong() * size.second <= ANIMATION_FRAME_PIXELS)
            BitmapFactory.decodeFile(frame.path)
        }, out) { done, total ->
            ensureDownloadActive()
            val overall = 50 + done * 50 / total
            if (overall > last[0]) {
                last[0] = overall
                updateProgress(illustId, format, overall)
            }
        }.getOrThrow()
        return out.path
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

    private fun widthHeightOf(entries: List<UgoiraFrame>): Pair<Int, Int> = decodeBounds(entries.first().file)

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
        const val DELAYS_FILE = "frame_delays.json"
    }
}
