package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.novel.export.planExportChapters
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.EpubImageSource
import com.pixiv.reader.core.novel.export.buildMarkdown
import com.pixiv.reader.core.novel.export.buildTxt
import com.pixiv.reader.core.novel.export.forEachPdfBlock
import com.pixiv.reader.core.novel.export.illustrations
import com.pixiv.reader.core.novel.export.imageReference
import com.pixiv.reader.core.novel.export.loadImages
import kotlinx.coroutines.ensureActive
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.format.renderNovelExportName
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.BatchPublication
import com.pixiv.reader.core.download.DownloadFailure
import com.pixiv.reader.core.download.ensureDownloadActive
import com.pixiv.reader.core.download.clearNovelCheckpoint
import com.pixiv.reader.core.download.novelCheckpointDirectory
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.novel.NovelContentLoader
import com.pixiv.reader.core.network.novel.fetchAllSeriesChapters
import com.pixiv.reader.core.network.novel.visibleChapters
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.feature.novel.R
import com.google.gson.Gson
import java.security.MessageDigest
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Request

internal const val LEGACY_PARTIAL_SCOPE = "partial"

// 导出以系列目录排序；同一组选章不因点选顺序或重复 ID 生成多份记录。
internal fun novelScopeKey(seriesId: Long?, chapterIds: List<Long>?): String = when {
    seriesId == null || seriesId <= 0L -> ""
    chapterIds.isNullOrEmpty() -> "series"
    else -> "partial_${selectionDigest(seriesId, chapterIds.distinct().sorted())}"
}

// 批量导出由外层 Worker 处理重试、暂停和终态，不能提前清空 activeBatchId。
internal fun independentFailureStatus(
    cause: Throwable,
    activeBatchId: Long?,
    failure: DownloadFailure,
): String? {
    if (cause is CancellationException) throw cause
    return if (activeBatchId == null) failure.status else null
}

// 排队期间可能有分册下架，不能用残缺的交集替换旧导出。
internal fun selectExportChapters(novels: List<Novel>, chapterIds: List<Long>?): List<Novel>? =
    planExportChapters(novels, chapterIds?.takeIf { it.isNotEmpty() }, Novel::id)

// 系列目录、选章或顺序变化后不能复用旧成品。单本仍兼容升级前的标记。
internal fun committedMarkerName(seriesId: Long?, orderedIds: List<Long>): String {
    if (seriesId == null || seriesId <= 0L) return ".committed_path"
    return ".committed_path_${selectionDigest(seriesId, orderedIds)}"
}

private fun selectionDigest(seriesId: Long, orderedIds: List<Long>): String {
    val selection = orderedIds.joinToString(",", prefix = "$seriesId:")
    return MessageDigest.getInstance("SHA-256").digest(selection.toByteArray()).toHexString()
}

/**
 * 导出目录优先用户 SAF，其次 Android 10+ 走 MediaStore 写 `Download/PixivReader/`，
 * Android 8-9 因后台 Worker 无法申请存储权限回退私有目录；断点缓存始终在 `filesDir/Downloads/novels/.export_*`，成功后清理。
 */
@Singleton
class NovelExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
    private val contentLoader: NovelContentLoader,
    private val downloadEntryDao: DownloadEntryDao,
    private val userPreferences: UserPreferences,
) {
    private val storage = NovelExportStorage(context, userPreferences)

    private fun cacheDir(novelId: Long, format: NovelExportFormat, scopeKey: String): File =
        novelCheckpointDirectory(context.filesDir, novelId, format.name, scopeKey).apply { mkdirs() }

    /**
     * 断点续传导出单本/整系列（`seriesId > 0`）/部分分册（`chapterIds` 非空时合并为单文件），
     * 返回本地路径或 `content://` URI；已缓存章节重跑时直接读盘跳过下载。
     */
    suspend fun exportResumable(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long? = null,
        chapterIds: List<Long>? = null,
        batch: BatchPublication? = null,
        failure: DownloadFailure = DownloadFailure.FINAL,
        legacyPartial: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        Log.d(
            TAG,
            "exportResumable 开始 novelId=$novelId format=$format seriesId=$seriesId chapterIds=$chapterIds"
        )
        val scopeKey = if (legacyPartial) LEGACY_PARTIAL_SCOPE else novelScopeKey(seriesId, chapterIds)
        val activeBatchId = batch?.id
        ensureDownloadActive()
        markDownloading(novelId, format, seriesId, scopeKey, activeBatchId)
        runCatching {
            val (chapters, coverNovel) = loadChaptersWithCache(
                novelId,
                format,
                seriesId,
                chapterIds,
                scopeKey,
                activeBatchId,
            )
            Log.d(
                TAG,
                "章节加载完成 count=${chapters.size} 首章id=${chapters.firstOrNull()?.first?.id}"
            )
            if (chapters.isEmpty()) error(context.getString(R.string.novel_export_no_chapters))
            val formatted = formatChapters(chapters)
            val cache = cacheDir(novelId, format, scopeKey)
            val committedMarker = File(cache, committedMarkerName(seriesId, chapters.map { it.first.id }))
            // 写盘后、落库前中断的重跑恢复：若上次已发布文件仍可读，直接复用其路径补写索引，避免 MediaStore 产生重复副本
            val reusedPath = storage.readReusableCommittedPath(committedMarker)
            val existingOwnPath = downloadEntryDao.get("novel", novelId, format.name, scopeKey)?.localPath
            val seriesTitle = coverNovel.series?.title
            val localPath = reusedPath ?: run {
                val (ext, mime) = formatMeta(format)
                val fileName = fileName(formatted.first().first, seriesTitle, scopeKey, ext)
                suspend fun publishBytes(bytes: ByteArray): String =
                    storage.writeExportFile(fileName, mime, bytes, novelId, existingOwnPath)

                val book = formatted.exportBook(seriesTitle)
                suspend fun publishFile(staged: File): String =
                    storage.writeExportFile(fileName, mime, staged, novelId, existingOwnPath)

                when (format) {
                    NovelExportFormat.TXT -> publishBytes(book.buildTxt().encodeToByteArray())
                    NovelExportFormat.EPUB -> withStagedEpub(
                        directory = cache,
                        book = book,
                        images = buildList {
                            val cover = coverNovel.image_urls?.medium ?: coverNovel.image_urls?.square_medium
                            if (!cover.isNullOrBlank()) add(EpubImageSource(cover, imageReference("cover", cover)))
                            book.illustrations().filterNotNullTo(this)
                        },
                        css = runCatching {
                            context.assets.open("epub/Main.css").bufferedReader().use { it.readText() }
                        }.getOrDefault(""),
                        downloadImage = ::downloadEpubImage,
                        publish = ::publishFile,
                    )
                    NovelExportFormat.MARKDOWN -> {
                        val images = book.loadImages(read = ::downloadImage)
                        publishBytes(book.buildMarkdown(images).encodeToByteArray())
                    }
                    NovelExportFormat.DOCX -> withStagedDocx(
                        cache, book, book.loadImages(read = ::downloadImage), ::publishFile,
                    )
                    NovelExportFormat.PDF -> publishBytes(buildPdfBytes(book))
                }
            }.also { written ->
                runCatching { committedMarker.writeText(written, Charsets.UTF_8) }
            }
            ensureDownloadActive()
            recordDownload(
                novelId,
                format,
                seriesId,
                coverNovel,
                localPath,
                chapters.size,
                scopeKey,
                batch,
            )
            // 老版记录没有选章标识，旧路径可能属于另一组分册。
            if (scopeKey != LEGACY_PARTIAL_SCOPE) storage.cleanupReplaced(existingOwnPath, localPath)
            if (!clearNovelCheckpoint(context.filesDir, novelId, format.name, scopeKey)) {
                Log.w(TAG, "小说断点未能完全清理 novelId=$novelId")
            }
            ExportResult(localPath, coverNovel, chapters.size)
        }.onSuccess { result ->
            Log.d(
                TAG,
                "导出成功 novelId=$novelId format=$format localPath=${result.localPath} 章节数=${result.chapterCount}"
            )
        }.onFailure {
            val status = independentFailureStatus(it, activeBatchId, failure)
            Log.e(
                TAG,
                "导出失败 novelId=$novelId format=$format seriesId=$seriesId chapterIds=$chapterIds",
                it
            )
            if (status != null) upsertIndex(novelId, format, seriesId, status, scopeKey = scopeKey)
        }
            .map { it.localPath }
    }

    private suspend fun loadChaptersWithCache(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        chapterIds: List<Long>? = null,
        scopeKey: String = "",
        activeBatchId: Long? = null,
    ): Pair<List<Pair<Novel, NovelDocument>>, Novel> {
        val cache = cacheDir(novelId, format, scopeKey)
        val chapters = if ((seriesId != null) && (seriesId > 0L)) {
            val novels = fetchAllSeriesChapters(pixivRepository, seriesId)
            Log.d(TAG, "系列分册获取完成 seriesId=$seriesId 总数=${novels.size}")
            if (novels.isEmpty()) error(context.getString(R.string.novel_export_series_empty))
            // 从入队到执行之间过滤条件可能发生变化，不能把缩水的目录写入整本键。
            val visible = novels.visibleChapters(userPreferences.feedFilter.first())
            if (chapterIds.isNullOrEmpty() && !visible.canExportWhole) error(context.getString(R.string.novel_export_no_chapters))
            val selected = selectExportChapters(visible.chapters, chapterIds)
                ?: error(context.getString(R.string.novel_export_no_chapters))
            var lastProgress = 0
            selected.mapIndexed { index, chapter ->
                val pair = loadChapterCached(cache, chapter.id, index)
                val progress = ((index + 1) * 100) / selected.size
                if (progress != lastProgress) {
                    updateProgress(novelId, format, progress, scopeKey, activeBatchId)
                    lastProgress = progress
                }
                pair
            }
        } else {
            listOf(
                loadChapterCached(cache, novelId, 0).also {
                    updateProgress(novelId, format, 100, scopeKey, activeBatchId)
                },
            )
        }
        if (chapters.isEmpty()) error(context.getString(R.string.novel_export_no_chapters))
        return chapters to chapters.first().first
    }

    private suspend fun loadChapterCached(
        cache: File,
        chapterId: Long,
        index: Int,
    ): Pair<Novel, NovelDocument> {
        return loadExportChapter(cache, chapterId, index) {
            val (detail, document) = contentLoader.load(chapterId).getOrThrow()
            (detail ?: error(context.getString(R.string.novel_not_found))) to document
        }
    }

    /**
     * 系列/部分导出卡片维度为系列而非首章，`title`/`payloadJson` 传 null 以保留入队快照不被首章覆盖；
     * 必须转发 `scopeKey`，否则终态会落到 `scopeKey=""` 另一主键行，导致系列卡与首章卡分裂。
     */
    private suspend fun recordDownload(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        coverNovel: Novel,
        localPath: String,
        chapterCount: Int,
        scopeKey: String,
        batch: BatchPublication?,
    ) {
        val seriesScope = scopeKey.isNotEmpty()
        upsertIndex(
            novelId = novelId,
            title = if (seriesScope) null else coverNovel.title,
            format = format,
            seriesId = seriesId,
            coverUrl = coverNovel.image_urls?.medium ?: coverNovel.image_urls?.square_medium,
            localPath = localPath,
            status = DownloadEntryEntity.STATUS_DONE,
            progress = 100,
            chapterCount = chapterCount,
            authorName = coverNovel.user?.name,
            authorAvatarUrl = coverNovel.user?.profile_image_urls?.best(),
            wordCount = coverNovel.text_length ?: 0,
            favoriteCount = coverNovel.total_bookmarks ?: 0,
            publishDate = coverNovel.create_date,
            seriesTitle = coverNovel.series?.title,
            payloadJson = if (seriesScope) null else Gson().toJson(coverNovel.toCardData()),
            scopeKey = scopeKey,
            activeBatchId = null,
            authorId = coverNovel.user?.id?.takeIf { it > 0L },
            commit = batch?.commit ?: downloadEntryDao::upsert,
        )
    }

    private suspend fun markDownloading(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        scopeKey: String,
        activeBatchId: Long? = null,
    ) = upsertIndex(
        novelId = novelId,
        format = format,
        seriesId = seriesId,
        status = DownloadEntryEntity.STATUS_DOWNLOADING,
        scopeKey = scopeKey,
        activeBatchId = activeBatchId,
    )

    private suspend fun updateProgress(
        novelId: Long,
        format: NovelExportFormat,
        progress: Int,
        scopeKey: String,
        activeBatchId: Long?,
    ) {
        try {
            downloadEntryDao.updateProgress("novel", novelId, format.name, progress, scopeKey, activeBatchId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "更新小说下载进度失败 novelId=$novelId", e)
        }
    }

    private suspend fun upsertIndex(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        status: String,
        title: String? = null,
        coverUrl: String? = null,
        localPath: String? = null,
        progress: Int = 0,
        chapterCount: Int = 0,
        authorName: String? = null,
        authorAvatarUrl: String? = null,
        wordCount: Int = 0,
        favoriteCount: Int = 0,
        publishDate: String? = null,
        seriesTitle: String? = null,
        payloadJson: String? = null,
        scopeKey: String = "",
        activeBatchId: Long? = null,
        authorId: Long? = null,
        commit: (suspend (DownloadEntryEntity) -> Unit)? = null,
    ) {
        val action: suspend () -> Unit = {
            // 开始和失败时没有完整展示字段，保留原卡片快照。
            val existing = downloadEntryDao.get("novel", novelId, format.name, scopeKey)
            val write = commit ?: downloadEntryDao::upsert
            write(
                DownloadEntryEntity(
                    targetId = novelId,
                    targetType = "novel",
                    // 新标题（无后缀基底）加格式后缀；中间态回退现有标题（已含后缀，不再重复拼接）
                    title = if (title != null) "$title（${format.name}）" else existing?.title,
                    coverUrl = coverUrl ?: existing?.coverUrl,
                    // 只有新文件发布成功后才能替换上一次的可读路径。
                    localPath = localPath ?: existing?.localPath,
                    status = status,
                    progress = progress,
                    pageCount = chapterCount,
                    seriesId = seriesId ?: existing?.seriesId,
                    format = format.name,
                    scopeKey = scopeKey,
                    authorName = authorName ?: existing?.authorName,
                    authorAvatarUrl = authorAvatarUrl ?: existing?.authorAvatarUrl,
                    wordCount = if (wordCount > 0) wordCount else existing?.wordCount ?: 0,
                    favoriteCount = if (favoriteCount > 0) favoriteCount else existing?.favoriteCount ?: 0,
                    publishDate = publishDate ?: existing?.publishDate,
                    seriesTitle = seriesTitle ?: existing?.seriesTitle,
                    payloadJson = payloadJson ?: existing?.payloadJson,
                    activeBatchId = activeBatchId,
                    authorId = authorId ?: existing?.authorId,
                ),
            )
        }
        if (commit != null) {
            action()
        } else {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "更新小说导出状态失败 novelId=$novelId", e)
            }
        }
    }

    private data class ExportResult(
        val localPath: String,
        val coverNovel: Novel,
        val chapterCount: Int
    )

    private suspend fun buildPdfBytes(book: ExportBook): ByteArray {
        // 行高倍数 = 1.6 基线 + 阅读器增量，对齐阅读器排版
        val layout = PdfLayoutSettings(
            fontSize = userPreferences.readerFontSize.first(),
            lineHeightMultiplier = 1.6f + userPreferences.readerLineSpacing.first(),
            indentCount = userPreferences.readerParagraphIndent.first(),
            paragraphSpacingEm = userPreferences.readerParagraphSpacing.first(),
        )
        val contents = buildPdfContents(book)
        Log.d(TAG, "buildPdfFile 内容块数=${contents.size} 图片块=${contents.count { it is PdfContent.Picture }}")
        return PdfRenderer.buildPdf(context, contents, layout).also {
            Log.d(TAG, "buildPdfFile PDF字节生成完成 size=${it.size} bytes")
        }
    }

    /** pdfbox 2.x 不支持嵌入 WebP，转 JPEG（质量 90）供 PDF 使用。 */
    private fun webpToJpeg(bytes: ByteArray): ByteArray? = runCatching {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()

    private suspend fun fileName(novel: Novel, seriesTitle: String?, scopeKey: String, extension: String): String {
        val isSingle = scopeKey.isEmpty()
        val template = if (isSingle) {
            userPreferences.novelFileNameTemplate.first()
        } else {
            userPreferences.novelFileNameTemplateSeries.first()
        }
        return renderNovelExportName(
            template = template,
            title = novel.title.orEmpty(),
            author = novel.user?.name,
            id = novel.id,
            seriesTitle = seriesTitle,
            publishDate = novel.create_date,
            favoriteCount = novel.total_bookmarks,
            seriesExport = !isSingle,
            extension = extension,
        )
    }

    private fun formatMeta(format: NovelExportFormat): Pair<String, String> = when (format) {
        NovelExportFormat.TXT -> "txt" to "text/plain"
        NovelExportFormat.EPUB -> "epub" to "application/epub+zip"
        NovelExportFormat.PDF -> "pdf" to "application/pdf"
        NovelExportFormat.MARKDOWN -> "md" to "text/markdown"
        NovelExportFormat.DOCX -> "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }

    private suspend fun buildPdfContents(book: ExportBook): List<PdfContent> {
        val job = currentCoroutineContext()
        val images = book.loadImages(read = ::downloadImage)
        return buildList {
            add(PdfContent.Text(book.textTitle, indent = false))
            book.metadata.forEach { add(PdfContent.Text(it, indent = false)) }
            add(PdfContent.Text("\n", indent = true))
            book.forEachPdfBlock(
                images, checkActive = { job.ensureActive() },
                text = { block ->
                    when (block) {
                        is NovelBlock.Paragraph -> add(PdfContent.Text(block.text, indent = true))
                        is NovelBlock.Heading -> add(PdfContent.Text("\n${block.text}\n", indent = false))
                        is NovelBlock.Quote -> add(PdfContent.Text("> ${stripIndent(block.text)}", indent = true))
                        is NovelBlock.Separator -> add(PdfContent.Text(block.symbol, indent = true))
                        is NovelBlock.Image -> Unit
                    }
                },
                picture = { img ->
                    if (img.mime == "image/webp") {
                        webpToJpeg(img.bytes)?.let { add(PdfContent.Picture(it, "image/jpeg")) }
                    } else {
                        add(PdfContent.Picture(img.bytes, img.mime))
                    }
                },
                endChapter = { add(PdfContent.Text("\n", indent = true)) },
            )
        }
    }

    private suspend fun downloadEpubImage(url: String, output: OutputStream): Boolean = try {
        val request = Request.Builder().url(url).build()
        pixivRepository.imageClient.newCall(request).executeCancellable { response ->
            if (!response.isSuccessful) return@executeCancellable false
            val jobContext = currentCoroutineContext()
            val body = response.body
            val copied = body.byteStream().copyForExport(jobContext) { buffer, count ->
                try {
                    output.write(buffer, 0, count)
                } catch (e: IOException) {
                    throw EpubImageWriteException(e)
                }
            }
            val expected = body.contentLength()
            copied > 0L && (expected == -1L || copied == expected)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: EpubImageWriteException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private class EpubImageWriteException(cause: IOException) : IOException(cause)

    private suspend fun downloadImage(url: String): ByteArray? = try {
        val request = Request.Builder().url(url).build()
        pixivRepository.imageClient.newCall(request).executeCancellable { response ->
            if (response.isSuccessful) response.body.bytes() else null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val TAG = "NovelExporter"
    }
}
