package com.pixiv.reader.feature.novel.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Novel
import com.pixiv.api.model.Series
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.format.renderNovelFileName
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.novel.NovelContentLoader
import com.pixiv.reader.core.network.novel.fetchAllSeriesChapters
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.util.htmlToPlainText
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ui.component.card.toCardData
import com.pixiv.reader.feature.novel.R
import com.google.gson.Gson
import com.zqc.opencc.android.lib.ChineseConverter
import com.zqc.opencc.android.lib.ConversionType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * 下载范围键：区分同一小说（同 targetId+format）的不同下载范围，避免互相顶替索引条目。
 * 单本=""；整系列="series"；部分分册="partial"。
 */
internal fun novelScopeKey(seriesId: Long?, chapterIds: List<Long>?): String = when {
    seriesId == null || seriesId <= 0L -> ""
    chapterIds.isNullOrEmpty() -> "series"
    else -> "partial"
}


/** 目标 SAF 导出目录失去写入授权或不可用时抛出，供批量下载区分当前目录失权与旧文件失权。 */
class SafExportPermissionException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

internal inline fun <T> publishMediaStoreEntry(
    publish: () -> T,
    rollback: () -> Unit,
): T = try {
    publish()
} catch (e: Exception) {
    runCatching(rollback)
    throw e
}

internal fun cleanupReplacedMediaStoreEntry(
    oldPath: String?,
    newPath: String,
    delete: (String) -> Int,
): Boolean {
    val replaced = oldPath?.takeIf {
        it.startsWith("content://media/") && newPath.startsWith("content://media/") && it != newPath
    } ?: return true
    return runCatching { delete(replaced) > 0 }.getOrDefault(false)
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
    private val exportDir: File
        get() = File(context.filesDir, "Downloads/novels").apply { mkdirs() }

    /** 断点缓存目录 `filesDir/Downloads/novels/.export_*`，按小说 ID、格式与 scopeKey 隔离防互相污染。 */
    private fun cacheDir(novelId: Long, format: NovelExportFormat, scopeKey: String): File {
        val scopePart = scopeKey.ifEmpty { "single" }
        return File(
            context.filesDir,
            "Downloads/novels/.export_${novelId}_${format.name}_$scopePart"
        ).apply { mkdirs() }
    }

    /**
     * 断点续传导出单本/整系列（`seriesId > 0`）/部分分册（`chapterIds` 非空时合并为单文件），
     * 返回本地路径或 `content://` URI；已缓存章节重跑时直接读盘跳过下载。
     */
    suspend fun exportResumable(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long? = null,
        chapterIds: List<Long>? = null,
        activeBatchId: Long? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        Log.d(
            TAG,
            "exportResumable 开始 novelId=$novelId format=$format seriesId=$seriesId chapterIds=$chapterIds"
        )
        val scopeKey = novelScopeKey(seriesId, chapterIds)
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
            val formatted = formatChapters(chapters, simplifyConverter())
            val cache = cacheDir(novelId, format, scopeKey)
            val committedMarker = File(cache, COMMITTED_PATH_MARKER)
            // 写盘后、落库前中断的重跑恢复：若上次已发布文件仍可读，直接复用其路径补写索引，避免 MediaStore 产生重复副本
            val reusedPath = readReusableCommittedPath(committedMarker)
            val existingOwnPath = downloadEntryDao.get("novel", novelId, format.name, scopeKey)?.localPath
            val localPath = reusedPath ?: when (format) {
                NovelExportFormat.TXT -> buildTxtFile(
                    formatted,
                    seriesTitle = coverNovel.series?.title,
                    scopeKey = scopeKey,
                    novelId = novelId,
                    existingOwnPath = existingOwnPath,
                )

                NovelExportFormat.EPUB -> buildEpubFile(
                    formatted,
                    seriesTitle = coverNovel.series?.title,
                    coverNovel = coverNovel,
                    scopeKey = scopeKey,
                    novelId = novelId,
                    existingOwnPath = existingOwnPath,
                )

                NovelExportFormat.MARKDOWN -> buildMarkdownFile(
                    formatted,
                    seriesTitle = coverNovel.series?.title,
                    scopeKey = scopeKey,
                    novelId = novelId,
                    existingOwnPath = existingOwnPath,
                )

                NovelExportFormat.DOCX -> buildDocxFile(
                    formatted,
                    seriesTitle = coverNovel.series?.title,
                    scopeKey = scopeKey,
                    novelId = novelId,
                    existingOwnPath = existingOwnPath,
                )

                NovelExportFormat.PDF -> buildPdfFile(
                    formatted,
                    seriesTitle = coverNovel.series?.title,
                    scopeKey = scopeKey,
                    novelId = novelId,
                    existingOwnPath = existingOwnPath,
                )
            }.also { written ->
                runCatching { committedMarker.writeText(written, Charsets.UTF_8) }
            }
            // 终态写库纳入 runCatching 强一致提交：索引落库失败不再吞异常
            recordDownload(
                novelId,
                format,
                seriesId,
                coverNovel,
                localPath,
                chapters.size,
                scopeKey,
            )
            if (!cleanupReplacedMediaStoreEntry(existingOwnPath, localPath) { oldPath ->
                    context.contentResolver.delete(oldPath.toUri(), null, null)
                }) {
                Log.w(TAG, "清理旧 MediaStore 导出失败 oldPath=$existingOwnPath newPath=$localPath")
            }
            cache.deleteRecursively()
            ExportResult(localPath, coverNovel, chapters.size)
        }.onSuccess { result ->
            Log.d(
                TAG,
                "导出成功 novelId=$novelId format=$format localPath=${result.localPath} 章节数=${result.chapterCount}"
            )
        }.onFailure {
            // 协程取消（用户删除任务 / Worker 停止）不落 failed：保留已缓存章节供下次续传，
            // 也避免已删除的下载条目被「复活」成失败卡并触发重试
            if (it is CancellationException) throw it
            Log.e(
                TAG,
                "导出失败 novelId=$novelId format=$format seriesId=$seriesId chapterIds=$chapterIds",
                it
            )
            markFailed(novelId, format, seriesId, scopeKey)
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
            val selected = if (chapterIds.isNullOrEmpty()) {
                novels
            } else {
                novels.filter { it.id in chapterIds }.ifEmpty {
                    error(context.getString(R.string.novel_export_no_chapters))
                }
            }
            selected.mapIndexed { index, chapter ->
                val pair = loadChapterCached(cache, chapter.id, index)
                updateProgress(novelId, format, seriesId, ((index + 1) * 100) / selected.size, scopeKey, activeBatchId)
                pair
            }
        } else {
            listOf(
                loadChapterCached(cache, novelId, 0).also {
                    updateProgress(novelId, format, seriesId, 100, scopeKey, activeBatchId)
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
        val cacheFile = File(cache, "chapter_${index}_$chapterId.json")
        if (cacheFile.exists()) {
            decodeChapterCache(cacheFile.readText(Charsets.UTF_8))?.let {
                Log.d(TAG, "章节缓存命中 index=$index chapterId=$chapterId")
                return it
            }
            Log.w(TAG, "章节缓存损坏，重新下载 index=$index chapterId=$chapterId")
        }
        val loaded = contentLoader.load(chapterId).getOrThrow()
        val detail = loaded.first ?: error(context.getString(R.string.novel_not_found))
        runCatching { cacheFile.writeText(encodeChapterCache(detail, loaded.second)) }
        Log.d(TAG, "章节网络加载完成 index=$index chapterId=$chapterId title=${detail.title}")
        return detail to loaded.second
    }

    /** 断点缓存 JSON 契约：`document` 字段经 [NovelDocumentCodec.encode] 写入，由 [decodeChapterCache] 恢复断点（运行时在用）。 */
    private fun encodeChapterCache(novel: Novel, document: NovelDocument): String {
        val obj = JSONObject()
        obj.put("id", novel.id)
        obj.put("title", novel.title.orEmpty())
        obj.put("caption", novel.caption.orEmpty())
        novel.create_date?.let { obj.put("createDate", it) }
        novel.text_length?.let { obj.put("textLength", it) }
        novel.total_bookmarks?.let { obj.put("totalBookmarks", it) }
        novel.series?.let {
            obj.put("seriesId", it.id)
            obj.put("seriesTitle", it.title.orEmpty())
        }
        novel.user?.let {
            obj.put("userName", it.name.orEmpty())
            // 作者 ID 与头像一并缓存，断点续传后文件名模板与下载索引快照仍可取回完整作者信息。
            obj.put("userId", it.id)
            it.profile_image_urls?.best()?.let { avatar -> obj.put("userAvatar", avatar) }
        }
        novel.image_urls?.medium?.let { obj.put("cover", it) }
        obj.put("document", NovelDocumentCodec.encode(document))
        return obj.toString()
    }

    /** 与 [encodeChapterCache] 配对，经 [NovelDocumentCodec.decode] 恢复断点缓存，损坏返回 null。 */
    private fun decodeChapterCache(json: String): Pair<Novel, NovelDocument>? = runCatching {
        val obj = JSONObject(json)
        val id = obj.optLong("id")
        val doc = NovelDocumentCodec.decode(obj.optString("document")) ?: return@runCatching null
        val userAvatar = obj.optString("userAvatar").ifEmpty { null }
        val novel = Novel(
            id = id,
            title = obj.optString("title"),
            caption = obj.optString("caption").ifEmpty { null },
            image_urls = ImageUrls(medium = obj.optString("cover").ifEmpty { null }),
            create_date = obj.optString("createDate").ifEmpty { null },
            text_length = if (obj.has("textLength")) obj.optInt("textLength") else null,
            total_bookmarks = if (obj.has("totalBookmarks")) obj.optInt("totalBookmarks") else null,
            series = if (obj.has("seriesId")) Series(
                obj.optLong("seriesId"),
                obj.optString("seriesTitle")
            ) else null,
            user = obj.optString("userName").takeIf { it.isNotEmpty() }
                ?.let {
                    User(
                        id = obj.optLong("userId", 0L),
                        name = it,
                        profile_image_urls = userAvatar?.let { url -> ImageUrls(medium = url) },
                    )
                },
        )
        novel to doc
    }.getOrNull()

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
        scopeKey: String = "",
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
            strict = true,
        )
    }

    private suspend fun markDownloading(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        scopeKey: String,
        activeBatchId: Long? = null,
    ) {
        upsertIndex(
            novelId = novelId, title = null, format = format, seriesId = seriesId, coverUrl = null,
            localPath = null, status = DownloadEntryEntity.STATUS_DOWNLOADING, progress = 0, chapterCount = 0,
            scopeKey = scopeKey,
            activeBatchId = activeBatchId,
        )
    }

    private suspend fun updateProgress(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        progress: Int,
        scopeKey: String = "",
        activeBatchId: Long? = null,
    ) {
        upsertIndex(
            novelId = novelId, title = null, format = format, seriesId = seriesId, coverUrl = null,
            localPath = null, status = DownloadEntryEntity.STATUS_DOWNLOADING, progress = progress, chapterCount = 0,
            scopeKey = scopeKey,
            activeBatchId = activeBatchId,
        )
    }

    private suspend fun markFailed(
        novelId: Long,
        format: NovelExportFormat,
        seriesId: Long?,
        scopeKey: String,
    ) {
        upsertIndex(
            novelId = novelId, title = null, format = format, seriesId = seriesId, coverUrl = null,
            localPath = null, status = DownloadEntryEntity.STATUS_FAILED, progress = 0, chapterCount = 0,
            scopeKey = scopeKey,
            activeBatchId = null,
        )
    }

    private suspend fun upsertIndex(
        novelId: Long,
        title: String?,
        format: NovelExportFormat,
        seriesId: Long?,
        coverUrl: String?,
        localPath: String?,
        status: String,
        progress: Int,
        chapterCount: Int,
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
        strict: Boolean = false,
    ) {
        val action: suspend () -> Unit = {
            // 中间态（markDownloading/updateProgress/markFailed）传入的展示字段为 null：
            // 与现有行合并防 REPLACE 抹掉卡片快照（待同步→下载中卡片不闪空）；终态字段齐全，合并不生效
            val existing = downloadEntryDao.get("novel", novelId, format.name, scopeKey)
            downloadEntryDao.upsert(
                DownloadEntryEntity(
                    targetId = novelId,
                    targetType = "novel",
                    // 新标题（无后缀基底）加格式后缀；中间态回退现有标题（已含后缀，不再重复拼接）
                    title = if (title != null) "$title（${format.name}）" else existing?.title,
                    coverUrl = coverUrl ?: existing?.coverUrl,
                    localPath = localPath,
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
        if (strict) {
            action()
        } else {
            runCatching { action() }
        }
    }

    private data class ExportResult(
        val localPath: String,
        val coverNovel: Novel,
        val chapterCount: Int
    )

    private suspend fun buildTxtFile(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
        scopeKey: String,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        val first = chapters.first().first
        val fileName = "${fileNameBase(first, seriesTitle, scopeKey)}.txt"
        return writeExportFile(
            fileName = fileName,
            mime = mimeFor(NovelExportFormat.TXT),
            bytes = buildTxt(chapters, seriesTitle).toByteArray(Charsets.UTF_8),
            novelId = novelId,
            existingOwnPath = existingOwnPath,
        )
    }

    private suspend fun buildEpubFile(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
        coverNovel: Novel,
        scopeKey: String,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        val first = chapters.first().first
        val fileName = "${fileNameBase(first, seriesTitle, scopeKey)}.epub"
        val images = mutableListOf<ExportImage>()
        // 封面：保留真实格式扩展名与 MIME，避免非 JPG 资源与容器元数据不一致。
        val coverUrl = coverNovel.image_urls?.medium ?: coverNovel.image_urls?.square_medium
        if (!coverUrl.isNullOrBlank()) {
            val coverMime = mimeFromUrl(coverUrl)
            val coverExt = extForMime(coverMime)
            downloadImage(coverUrl)?.let { images += ExportImage("cover.$coverExt", it, mime = coverMime) }
        }
        chapters.forEachIndexed { ci, (_, document) ->
            document.blocks.filterIsInstance<NovelBlock.Image>().forEachIndexed { ii, img ->
                if (img.url.startsWith("pixivimage:") || img.url.startsWith("uploadedimage:")) return@forEachIndexed
                val imgMime = mimeFromUrl(img.url)
                val imgExt = extForMime(imgMime)
                downloadImage(img.url)?.let { images += ExportImage("img_${ci}_${ii}.$imgExt", it, mime = imgMime) }
            }
        }
        val css = runCatching {
            context.assets.open("epub/Main.css").bufferedReader().use { it.readText() }
        }.getOrDefault("")
        return writeExportFile(
            fileName = fileName,
            mime = mimeFor(NovelExportFormat.EPUB),
            bytes = buildEpub(chapters, seriesTitle, images, css),
            novelId = novelId,
            existingOwnPath = existingOwnPath,
        )
    }

    private suspend fun buildMarkdownFile(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
        scopeKey: String,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        val first = chapters.first().first
        val fileName = "${fileNameBase(first, seriesTitle, scopeKey)}.md"
        val images = downloadImages(chapters)
        Log.d(TAG, "buildMarkdownFile 开始 fileName=$fileName 内嵌图片=${images.count { it != null }}")
        return writeExportFile(
            fileName = fileName,
            mime = mimeFor(NovelExportFormat.MARKDOWN),
            bytes = buildMarkdown(chapters, seriesTitle, images).toByteArray(Charsets.UTF_8),
            novelId = novelId,
            existingOwnPath = existingOwnPath,
        )
    }

    private suspend fun buildDocxFile(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
        scopeKey: String,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        val first = chapters.first().first
        val fileName = "${fileNameBase(first, seriesTitle, scopeKey)}.docx"
        val images = downloadImages(chapters)
        Log.d(
            TAG,
            "buildDocxFile 开始 fileName=$fileName 章节数=${chapters.size} 内嵌图片=${images.count { it != null }}"
        )
        return writeExportFile(
            fileName = fileName,
            mime = mimeFor(NovelExportFormat.DOCX),
            bytes = buildDocx(chapters, seriesTitle, images),
            novelId = novelId,
            existingOwnPath = existingOwnPath,
        )
    }

    private suspend fun buildPdfFile(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
        scopeKey: String,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        val first = chapters.first().first
        val fileName = "${fileNameBase(first, seriesTitle, scopeKey)}.pdf"
        Log.d(TAG, "buildPdfFile 开始 fileName=$fileName 章节数=${chapters.size}")
        // 行高倍数 = 1.6 基线 + 阅读器增量，对齐阅读器排版
        val layout = PdfLayoutSettings(
            fontSize = userPreferences.readerFontSize.first(),
            lineHeightMultiplier = 1.6f + userPreferences.readerLineSpacing.first(),
            indentCount = userPreferences.readerParagraphIndent.first(),
            paragraphSpacingEm = userPreferences.readerParagraphSpacing.first(),
        )
        Log.d(
            TAG,
            "PDF 排版参数 fontSize=${layout.fontSize} 行高倍数=${layout.lineHeightMultiplier} " +
                    "缩进数=${layout.indentCount} 段距em=${layout.paragraphSpacingEm}"
        )
        val contents = buildPdfContents(chapters, seriesTitle)
        val pictureCount = contents.count { it is PdfContent.Picture }
        Log.d(TAG, "buildPdfFile 内容块数=${contents.size} 图片块=$pictureCount")
        val bytes = PdfRenderer.buildPdf(context, contents, layout)
        Log.d(TAG, "buildPdfFile PDF字节生成完成 size=${bytes.size} bytes")
        return writeExportFile(
            fileName = fileName,
            mime = mimeFor(NovelExportFormat.PDF),
            bytes = bytes,
            novelId = novelId,
            existingOwnPath = existingOwnPath,
        )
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

    /** 返回列表与全局插图块序严格等长，未解析标记或失败项以 null 占位，防止下游按块序取图整体错位。 */
    private suspend fun downloadImages(
        chapters: List<Pair<Novel, NovelDocument>>,
    ): List<ExportImage?> {
        val images = mutableListOf<ExportImage?>()
        // 单调递增全局序号，避免单章超过 100 张图时文件名与 docPr id 冲突。
        var imageSeq = 0
        chapters.forEachIndexed { ci, (_, document) ->
            document.blocks.filterIsInstance<NovelBlock.Image>()
                .forEachIndexed { ii, img ->
                    if (img.url.startsWith("pixivimage:") || img.url.startsWith("uploadedimage:")) {
                        images += null
                        return@forEachIndexed
                    }
                    val bytes = downloadImage(img.url)
                    if (bytes == null) {
                        images += null
                        return@forEachIndexed
                    }
                    val dims = imageDimensions(bytes)
                    val mime = mimeFromUrl(img.url)
                    if (dims == null) {
                        Log.w(
                            TAG,
                            "插图尺寸解析失败，跳过 chapter=$ci index=$ii url=${img.url.take(80)}"
                        )
                        images += null
                        return@forEachIndexed
                    }
                    val ext = extForMime(mime)
                    images += ExportImage(
                        ref = "image${++imageSeq}.$ext",
                        bytes = bytes,
                        mime = mime,
                        width = dims.first,
                        height = dims.second,
                    )
                }
        }
        return images
    }

    private fun extForMime(mime: String): String = when (mime) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        else -> "jpg"
    }

    private suspend fun fileNameBase(novel: Novel, seriesTitle: String?, scopeKey: String): String {
        val isSingle = scopeKey.isEmpty()
        val template = if (isSingle) {
            userPreferences.novelFileNameTemplate.first()
        } else {
            userPreferences.novelFileNameTemplateSeries.first()
        }
        return renderNovelFileName(
            template = template,
            title = novel.title.orEmpty(),
            author = novel.user?.name,
            id = novel.id,
            seriesTitle = seriesTitle,
            publishDate = novel.create_date,
            favoriteCount = novel.total_bookmarks,
            fallbackTemplate = if (isSingle) {
                NovelFileNameTemplate.DEFAULT_SINGLE
            } else {
                NovelFileNameTemplate.DEFAULT_SERIES
            },
        )
    }

    private suspend fun writeExportFile(
        fileName: String,
        mime: String,
        bytes: ByteArray,
        novelId: Long,
        existingOwnPath: String?,
    ): String {
        Log.d(TAG, "writeExportFile 开始 fileName=$fileName mime=$mime size=${bytes.size} bytes")
        val dirUri = userPreferences.novelExportDir.first()
        if (dirUri.isBlank()) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Log.d(
                    TAG,
                    "writeExportFile 目标=MediaStore(Download/PixivReader) sdk=${Build.VERSION.SDK_INT}"
                )
                writeToMediaStore(fileName, mime, bytes)
            } else {
                // Android 8-9 公共目录需运行时权限，后台 Worker 无法申请，回退私有目录；同名冲突附加 novelId 避免覆盖他作
                val initial = File(exportDir, fileName)
                val target = if (initial.exists() && initial.path != existingOwnPath) {
                    File(exportDir, disambiguateFileName(fileName, novelId))
                } else {
                    initial
                }
                target.writeBytes(bytes)
                Log.d(TAG, "writeExportFile 目标=私有目录 path=${target.path} size=${target.length()}")
                target.path
            }
        }
        Log.d(TAG, "writeExportFile 目标=SAF树 dirUri=$dirUri")
        val tree = try {
            DocumentFile.fromTreeUri(context, dirUri.toUri())
        } catch (e: SecurityException) {
            throw SafExportPermissionException(context.getString(R.string.novel_export_dir_unavailable), e)
        }
        if (tree == null || !tree.exists() || !tree.canWrite()) {
            throw SafExportPermissionException(context.getString(R.string.novel_export_dir_unavailable))
        }
        // 仅当同名文件确属同一小说的旧产物时覆写，否则追加 novelId 防批量导出同名小说互相覆盖
        val existingDoc = runCatching { tree.findFile(fileName) }.getOrNull()
        val finalName = when {
            existingDoc == null -> fileName
            existingDoc.uri.toString() == existingOwnPath -> {
                existingDoc.delete()
                fileName
            }
            else -> {
                val unique = disambiguateFileName(fileName, novelId)
                val uniqueExisting = runCatching { tree.findFile(unique) }.getOrNull()
                if (uniqueExisting?.uri?.toString() == existingOwnPath) {
                    uniqueExisting?.delete()
                }
                unique
            }
        }
        val doc = try {
            tree.createFile(mime, finalName)
        } catch (e: SecurityException) {
            throw SafExportPermissionException(context.getString(R.string.novel_export_create_failed), e)
        } ?: error(context.getString(R.string.novel_export_create_failed))
        try {
            context.contentResolver.openOutputStream(doc.uri)?.use { it.write(bytes) }
                ?: error(context.getString(R.string.novel_export_write_failed))
        } catch (e: SecurityException) {
            runCatching { doc.delete() }
            throw SafExportPermissionException(context.getString(R.string.novel_export_write_failed), e)
        } catch (e: Exception) {
            runCatching { doc.delete() }
            throw e
        }
        Log.d(TAG, "writeExportFile SAF写入完成 uri=${doc.uri}")
        return doc.uri.toString()
    }

    private fun readReusableCommittedPath(marker: File): String? {
        if (!marker.exists()) return null
        val path = runCatching { marker.readText(Charsets.UTF_8).trim() }.getOrNull()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val readable = if (path.startsWith("content://")) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(path.toUri(), "r")?.use { it.length != 0L } == true
            }.getOrDefault(false)
        } else {
            val f = File(path)
            f.exists() && f.length() > 0L
        }
        return if (readable) path else null
    }

    private fun disambiguateFileName(fileName: String, novelId: Long): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) {
            "${fileName.substring(0, dot)}_$novelId${fileName.substring(dot)}"
        } else {
            "${fileName}_$novelId"
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToMediaStore(fileName: String, mime: String, bytes: ByteArray): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/PixivReader"
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error(context.getString(R.string.novel_export_create_failed))
        Log.d(TAG, "writeToMediaStore 占位条目插入成功 uri=$uri")
        return publishMediaStoreEntry(
            publish = {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error(context.getString(R.string.novel_export_write_failed))
                Log.d(TAG, "writeToMediaStore 写入完成 size=${bytes.size} bytes")
                val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                val updated = resolver.update(uri, published, null, null)
                check(updated > 0) { context.getString(R.string.novel_export_write_failed) }
                Log.d(TAG, "writeToMediaStore IS_PENDING 置 0 完成 updated=$updated uri=$uri")
                uri.toString()
            },
            rollback = { resolver.delete(uri, null, null) },
        )
    }

    private fun mimeFor(format: NovelExportFormat): String = when (format) {
        NovelExportFormat.TXT -> "text/plain"
        NovelExportFormat.EPUB -> "application/epub+zip"
        NovelExportFormat.PDF -> "application/pdf"
        NovelExportFormat.MARKDOWN -> "text/markdown"
        NovelExportFormat.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }

    private suspend fun buildPdfContents(
        chapters: List<Pair<Novel, NovelDocument>>,
        seriesTitle: String?,
    ): List<PdfContent> {
        val images = downloadImages(chapters)
        var imgIdx = 0
        val contents = mutableListOf<PdfContent>()
        val first = chapters.first().first
        contents += PdfContent.Text(first.title.orEmpty(), indent = false)
        first.user?.name?.takeIf { it.isNotBlank() }?.let {
            contents += PdfContent.Text("作者：$it", indent = false)
        }
        if (!seriesTitle.isNullOrBlank()) contents += PdfContent.Text(
            "系列：$seriesTitle",
            indent = false
        )
        first.caption?.takeIf { it.isNotBlank() }?.let {
            contents += PdfContent.Text("简介：${htmlToPlainText(it)}", indent = false)
        }
        contents += PdfContent.Text("\n", indent = true)
        chapters.forEach { (novel, document) ->
            if (chapters.size > 1) {
                contents += PdfContent.Text("\n${novel.title}\n", indent = false)
            }
            document.blocks.forEach { block ->
                when (block) {
                    is NovelBlock.Paragraph -> contents += PdfContent.Text(
                        stripIndent(block.text),
                        indent = true
                    )

                    is NovelBlock.Heading -> contents += PdfContent.Text(
                        "\n${block.text}\n",
                        indent = false
                    )

                    is NovelBlock.Quote -> contents += PdfContent.Text(
                        "> ${stripIndent(block.text)}",
                        indent = true
                    )

                    is NovelBlock.Image -> {
                        val img = images.getOrNull(imgIdx)
                        imgIdx++
                        if (img != null) {
                            // pdfbox 2.x 不支持嵌入 WebP，先转 JPEG
                            if (img.mime == "image/webp") {
                                webpToJpeg(img.bytes)?.let {
                                    contents += PdfContent.Picture(it, "image/jpeg")
                                } ?: Log.w(TAG, "webp 转 jpg 失败，跳过该图")
                            } else {
                                contents += PdfContent.Picture(img.bytes, img.mime)
                            }
                        }
                    }

                    is NovelBlock.Separator -> contents += PdfContent.Text(
                        block.symbol,
                        indent = true
                    )
                }
            }
            contents += PdfContent.Text("\n", indent = true)
        }
        return contents
    }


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

    /** 首次调用由 OpenCC 自动解压词典到 filesDir；转换失败回退原文避免中断导出。 */
    private fun simplifyConverter(): (String) -> String = { text ->
        runCatching { ChineseConverter.convert(text, ConversionType.T2S, context) }.getOrDefault(
            text
        )
    }

    companion object {
        private const val TAG = "NovelExporter"
        private const val COMMITTED_PATH_MARKER = ".committed_path"
    }
}
