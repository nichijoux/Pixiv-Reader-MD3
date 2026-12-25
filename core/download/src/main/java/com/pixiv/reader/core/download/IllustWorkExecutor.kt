package com.pixiv.reader.core.download

import android.content.Context
import android.graphics.BitmapFactory
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.target
import com.pixiv.reader.core.network.illust.IllustDownloadWorker
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.snapshotPayload
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 作品级插画/漫画下载执行器：供 [IllustDownloadWorker] 与批量下载共用，
 * 统一页数完整性校验、页进度加权、真实宽高解析与最终索引强一致提交。
 */
@Singleton
class IllustWorkExecutor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
    private val pageDownloader: IllustPageDownloader,
    private val downloadEntryDao: DownloadEntryDao,
    private val configProvider: IllustDownloadConfigProvider,
    private val galleryExporter: IllustGalleryExporter,
    private val claims: DownloadClaimRegistry,
) {

    /**
     * 下载指定作品（[pageIndex] `< 0` 下载全部页，否则下载单页）。
     * - [expectedPageCount] > 0 时强制核验解析后页数不得少于预期，且全部页落盘后通过 [DownloadIntegrityChecker] 才提交 `done`。
     * - [refreshedPages] 用于跨重试记录本次已刷新的页下标，避免关闭「跳过已下载」时重下已完成的页。
     */
    suspend fun download(
        illust: Illust,
        pageIndex: Int = -1,
        scopeKey: String = "",
        batch: BatchPublication? = null,
        forceOverwrite: Boolean = false,
        expectedPageCount: Int = 0,
        refreshedPages: MutableSet<Int>? = null,
    ) {
        val resolved = resolveCompleteIllust(illust, expectedPageCount)
        val pages = resolved.toPages()
        if (pages.isEmpty()) error(context.getString(CoreR.string.core_illust_page_no_image))
        val exportConfig = configProvider.current()
        // 批量重下时保留已发布的索引，整作校验成功后才交接目录，取消不能删掉旧作品。
        val keepPublished = batch != null &&
            downloadEntryDao.get("illust", resolved.id)?.status == DownloadEntryEntity.STATUS_DONE

        val single = pageIndex >= 0
        val targetTotal = pages.size
        val indices = downloadPages(pages.size, maxOf(expectedPageCount, resolved.page_count), pageIndex.takeIf { single })
        claims.withClaim(ArtifactKey.illustFiles(resolved.id), waitForRelease = true) {
            for (index in indices) {
                ensureDownloadActive()
                downloadPage(
                    illust = resolved,
                    page = pages[index],
                    index = index,
                    total = targetTotal,
                    single = single,
                    scopeKey = scopeKey,
                    keepPublished = keepPublished,
                    batch = batch,
                    forceOverwrite = forceOverwrite,
                    refreshedPages = refreshedPages,
                    exportConfig = exportConfig,
                )
            }
        }
    }

    suspend fun downloadById(
        illustId: Long,
        pageIndex: Int = -1,
        scopeKey: String = "",
        batch: BatchPublication? = null,
        forceOverwrite: Boolean = false,
        expectedPageCount: Int = 0,
        refreshedPages: MutableSet<Int>? = null,
    ) {
        val illust = pixivRepository.api.getIllust(illustId).illust
            ?: error(context.getString(CoreR.string.core_illust_work_not_found))
        require(illust.id == illustId)
        download(
            illust = illust,
            pageIndex = pageIndex,
            scopeKey = scopeKey,
            batch = batch,
            forceOverwrite = forceOverwrite,
            expectedPageCount = expectedPageCount,
            refreshedPages = refreshedPages,
        )
    }

    /** 列表接口偶发缺多页 meta_pages 或缺原图 URL 时回查详情，避免用低清预览图冒充完整原图。 */
    private suspend fun resolveCompleteIllust(illust: Illust, expectedPageCount: Int): Illust {
        val pages = illust.toPages()
        val expected = maxOf(expectedPageCount, illust.page_count, 1)
        val hasAllPages = pages.size >= expected
        val hasOriginals = pages.isNotEmpty() && pages.all { !it.originalUrl.isNullOrBlank() }
        if (hasAllPages && hasOriginals) return illust
        return pixivRepository.api.getIllust(illust.id).illust?.takeIf { it.id == illust.id } ?: illust
    }

    private suspend fun downloadPage(
        illust: Illust,
        page: IllustPageInfo,
        index: Int,
        total: Int,
        single: Boolean,
        scopeKey: String,
        keepPublished: Boolean,
        batch: BatchPublication?,
        forceOverwrite: Boolean,
        refreshedPages: MutableSet<Int>?,
        exportConfig: IllustDownloadConfig,
    ) {
        val activeBatchId = batch?.id
        val url = page.originalUrl?.takeIf(String::isNotBlank)
            ?: error(context.getString(CoreR.string.core_illust_page_no_image))
        val dir = File(context.filesDir, "Downloads/pixiv_${illust.id}").apply { mkdirs() }
        val base = if (single) 0 else (index * 100) / total
        val nextBase = if (single) 100 else ((index + 1) * 100) / total
        val span = nextBase - base

        val baseEntry = DownloadEntryEntity(
            targetId = illust.id,
            targetType = IllustDownloadWorker.TARGET_TYPE,
            scopeKey = scopeKey,
            title = illust.title.orEmpty(),
            coverUrl = illust.bestCoverUrl,
            localPath = dir.path,
            status = DownloadEntryEntity.STATUS_DOWNLOADING,
            progress = base,
            pageCount = total,
            width = illust.width,
            height = illust.height,
            payloadJson = DownloadQueue.withPageIndex(illust.snapshotPayload(), index.takeIf { single }),
            activeBatchId = activeBatchId,
            authorId = illust.user?.id?.takeIf { it > 0L },
            authorName = illust.user?.name,
        )
        if (!keepPublished) downloadEntryDao.upsert(baseEntry)

        var lastWritten = base
        var lastWriteAt = 0L
        val shouldForcePage = forceOverwrite && (refreshedPages == null || index !in refreshedPages)
        pageDownloader.downloadPage(
            illustId = illust.id,
            pageIndex = index,
            url = url,
            forceOverwrite = shouldForcePage,
            keepPublished = keepPublished,
            onProgress = progress@{ done, totalBytes ->
                if (keepPublished) return@progress
                val pagePct =
                    if (totalBytes > 0) ((done * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
                val overall = (base + pagePct * span / 100).coerceIn(0, 100)
                val now = System.currentTimeMillis()
                if (overall - lastWritten >= 1 && (now - lastWriteAt >= PROGRESS_THROTTLE_MS || overall == nextBase)) {
                    lastWritten = overall
                    lastWriteAt = now
                    downloadEntryDao.updateProgress(
                        IllustDownloadWorker.TARGET_TYPE, illust.id, "", overall, scopeKey, activeBatchId,
                    )
                }
            },
        ).getOrThrow()
        refreshedPages?.add(index)
        ensureDownloadActive()
        val current = downloadEntryDao.get(baseEntry.targetType, baseEntry.targetId, baseEntry.format, scopeKey)
        val owned = if (keepPublished) current?.status == DownloadEntryEntity.STATUS_DONE
            else current?.status == baseEntry.status && current.activeBatchId == activeBatchId
        check(baseEntry.target.canPublish(baseEntry.status, owned))

        val file = File(dir, "p_${index + 1}.jpg")
        galleryExporter.exportPage(
            sourceFile = file,
            illust = illust,
            pageIndex = index,
            pageCount = total,
            sourceUrl = url,
            config = exportConfig,
        )
        val (fileWidth, fileHeight) = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, opts)
            opts.outWidth to opts.outHeight
        }.getOrElse { 0 to 0 }

        val isLast = single || index == total - 1
        if (keepPublished && !isLast) return
        if (!single && isLast) {
            val integrity = DownloadIntegrityChecker.checkIllustDir(dir, total)
            if (integrity != IntegrityResult.COMPLETE) {
                error("illust integrity check failed ($integrity) for illust=${illust.id} pages=$total")
            }
        }
        ensureDownloadActive()
        // 终态统一将 activeBatchId 置 null，避免后续独立重试或通知分流沿用旧批次归属。
        val commit = if (isLast && batch != null) batch.commit else downloadEntryDao::upsert
        commit(
            baseEntry.copy(
                status = if (isLast) DownloadEntryEntity.STATUS_DONE else DownloadEntryEntity.STATUS_DOWNLOADING,
                progress = if (isLast) 100 else nextBase.coerceIn(0, 100),
                width = if (page.width > 0) page.width else fileWidth.takeIf { it > 0 } ?: illust.width,
                height = if (page.height > 0) page.height else fileHeight.takeIf { it > 0 } ?: illust.height,
                activeBatchId = if (isLast) null else activeBatchId,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    private companion object {
        const val PROGRESS_THROTTLE_MS = 300L
    }
}
