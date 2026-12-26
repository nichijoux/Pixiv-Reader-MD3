package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.common.download.LEGACY_PARTIAL_SCOPE
import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.common.download.selectionDigest

import com.pixiv.reader.core.novel.export.planExportChapters
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.ExportImage
import com.pixiv.reader.core.novel.export.ExportResources
import com.pixiv.reader.core.novel.export.stageExport
import com.pixiv.reader.core.novel.export.writeDocument
import com.pixiv.reader.core.novel.export.forEachPdfBlock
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
import com.pixiv.reader.core.download.bindDownloadCheckpoint
import com.pixiv.reader.core.download.clearNovelCheckpoint
import com.pixiv.reader.core.download.novelCheckpointDirectory
import com.pixiv.reader.core.network.novel.NovelContentLoader
import com.pixiv.reader.core.network.novel.fetchAllSeriesChapters
import com.pixiv.reader.core.network.novel.visibleChapters
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.feature.novel.R
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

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
    private val gson = Gson()
    private val storage = NovelExportStorage(context, userPreferences)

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
        val scopeKey = if (legacyPartial) LEGACY_PARTIAL_SCOPE else novelScopeKey(seriesId, chapterIds)
        val activeBatchId = batch?.id
        ensureDownloadActive()
        upsertIndex(novelId, format, seriesId, DownloadEntryEntity.STATUS_DOWNLOADING, scopeKey, activeBatchId)
        runCatching {
            val cache = novelCheckpointDirectory(context.filesDir, novelId, format.name, scopeKey)
            bindDownloadCheckpoint(cache, directory = true)
            val (chapters, coverNovel) = loadChaptersWithCache(
                cache,
                novelId,
                format,
                seriesId,
                chapterIds,
                scopeKey,
                activeBatchId,
            )
            val committedMarker = File(cache, committedMarkerName(seriesId, chapters.map { it.first.id }))
            // 写盘后、落库前中断的重跑恢复：若上次已发布文件仍可读，直接复用其路径补写索引，避免 MediaStore 产生重复副本
            val reusedPath = storage.readReusableCommittedPath(committedMarker)
            val existingOwnPath = downloadEntryDao.get("novel", novelId, format.name, scopeKey)?.localPath
            val seriesTitle = coverNovel.series?.title
            val localPath = reusedPath ?: run {
                val (ext, mime) = formatMeta(format)
                val fileName = fileName(coverNovel, seriesTitle, scopeKey, ext)
                val book = formatChapters(chapters).exportBook(seriesTitle)
                val job = currentCoroutineContext()
                val resources = ExportResources(
                    pixivRepository.media,
                    css = {
                        runCatching {
                            context.assets.open("epub/Main.css").bufferedReader().use { it.readText() }
                        }.getOrDefault("")
                    },
                    scratch = File(cache, ".epub-image.part"),
                    cover = coverNovel.image_urls?.medium ?: coverNovel.image_urls?.square_medium,
                )
                val active = { ensureDownloadActive(job) }
                stageExport(File(cache, ".$ext.part"), active, write = { output ->
                    book.writeDocument(ext, output, resources, active) { images, target, check ->
                        val prefs = userPreferences.readerSettings.first()
                        val layout = PdfLayoutSettings(
                            fontSize = prefs.fontSize,
                            lineHeightMultiplier = 1.6f + prefs.lineHeight,
                            indentCount = prefs.paragraphIndent,
                            paragraphSpacingEm = prefs.paragraphSpacing,
                        )
                        PdfRenderer.writePdf(context, buildPdfContents(book, images, check), layout, target, check)
                    }
                }) { file ->
                    storage.writeExportFile(fileName, mime, file, novelId, existingOwnPath, committedMarker)
                }
            }
            ensureDownloadActive()
            upsertIndex(
                novelId, format, seriesId, DownloadEntryEntity.STATUS_DONE, scopeKey,
                cover = coverNovel, path = localPath, count = chapters.size,
                commit = batch?.commit ?: downloadEntryDao::upsert,
            )
            // 老版记录没有选章标识，旧路径可能属于另一组分册。
            if (scopeKey != LEGACY_PARTIAL_SCOPE) storage.cleanupReplaced(existingOwnPath, localPath)
            if (!clearNovelCheckpoint(context.filesDir, novelId, format.name, scopeKey)) {
                Log.w(TAG, "小说断点未能完全清理 novelId=$novelId")
            }
            localPath
        }.onFailure {
            val status = independentFailureStatus(it, activeBatchId, failure)
            Log.e(
                TAG,
                "导出失败 novelId=$novelId format=$format seriesId=$seriesId chapterIds=$chapterIds",
                it
            )
            if (status != null) upsertIndex(novelId, format, seriesId, status, scopeKey = scopeKey)
        }
    }

    private suspend fun loadChaptersWithCache(
        cache: File,
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        chapterIds: List<Long>? = null,
        scopeKey: String = "",
        activeBatchId: Long? = null,
    ): Pair<List<Pair<Novel, NovelDocument>>, Novel> {
        val ids = if (seriesId != null && seriesId > 0L) {
            val novels = fetchAllSeriesChapters(pixivRepository, seriesId)
            if (novels.isEmpty()) error(context.getString(R.string.novel_export_series_empty))
            // 从入队到执行之间过滤条件可能发生变化，不能把缩水的目录写入整本键。
            val visible = novels.visibleChapters(userPreferences.feedFilter.first())
            if (chapterIds.isNullOrEmpty() && !visible.canExportWhole) error(context.getString(R.string.novel_export_no_chapters))
            selectExportChapters(visible.chapters, chapterIds)?.map(Novel::id)
                ?: error(context.getString(R.string.novel_export_no_chapters))
        } else listOf(novelId)
        val job = currentCoroutineContext()
        var lastProgress = 0
        val chapters = chapterCheckpoints(cache).read(
            ids, checkOwner = { ensureDownloadActive(job) },
            progress = { done, count ->
                val percent = done * 100 / count
                if (percent != lastProgress) {
                    updateProgress(novelId, format, percent, scopeKey, activeBatchId)
                    lastProgress = percent
                }
            },
        ) { _, id ->
            val (detail, document, current) = contentLoader.load(id).getOrThrow()
            check(current())
            (detail ?: error(context.getString(R.string.novel_not_found))) to document
        }
        return chapters to chapters.first().first
    }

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

    // 下载中和失败状态保留原卡片和可读路径。系列主键下的标题与快照也不能被首章覆盖。
    private suspend fun upsertIndex(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        status: String,
        scopeKey: String,
        activeBatchId: Long? = null,
        cover: Novel? = null,
        path: String? = null,
        count: Int = 0,
        commit: (suspend (DownloadEntryEntity) -> Unit)? = null,
    ) {
        suspend fun write() {
            val old = downloadEntryDao.get("novel", novelId, format.name, scopeKey)
            val single = cover?.takeIf { scopeKey.isEmpty() }
            val row = DownloadEntryEntity(
                targetId = novelId,
                targetType = "novel",
                title = single?.title?.let { "$it（${format.name}）" } ?: old?.title,
                coverUrl = cover?.image_urls?.medium ?: cover?.image_urls?.square_medium ?: old?.coverUrl,
                localPath = path ?: old?.localPath,
                status = status,
                progress = if (path == null) 0 else 100,
                pageCount = count,
                seriesId = seriesId ?: old?.seriesId,
                format = format.name,
                scopeKey = scopeKey,
                authorName = cover?.user?.name ?: old?.authorName,
                authorAvatarUrl = cover?.user?.profile_image_urls?.best() ?: old?.authorAvatarUrl,
                wordCount = cover?.text_length?.takeIf { it > 0 } ?: old?.wordCount ?: 0,
                favoriteCount = cover?.total_bookmarks?.takeIf { it > 0 } ?: old?.favoriteCount ?: 0,
                publishDate = cover?.create_date ?: old?.publishDate,
                seriesTitle = cover?.series?.title ?: old?.seriesTitle,
                payloadJson = single?.let { gson.toJson(it.toCardData()) } ?: old?.payloadJson,
                activeBatchId = activeBatchId,
                authorId = cover?.user?.id?.takeIf { it > 0L } ?: old?.authorId,
            )
            if (commit != null) commit(row) else downloadEntryDao.upsert(row)
        }
        if (commit != null) return write()
        try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "更新小说导出状态失败 novelId=$novelId", e)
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

    private fun buildPdfContents(
        book: ExportBook,
        images: List<ExportImage?>,
        checkActive: () -> Unit,
    ): List<PdfContent> {
        return buildList {
            add(PdfContent.Text(book.textTitle, indent = false))
            book.metadata.forEach { add(PdfContent.Text(it, indent = false)) }
            add(PdfContent.Text("\n", indent = true))
            book.forEachPdfBlock(
                images, checkActive,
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

    companion object {
        private const val TAG = "NovelExporter"
    }
}
