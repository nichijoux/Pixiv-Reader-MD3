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

    // 强制重下时，批次在多次尝试之间保留 refreshedPages，避免再下载已刷新的页。
    suspend fun downloadById(
        illustId: Long,
        pageIndex: Int = -1,
        scopeKey: String = "",
        batch: BatchPublication? = null,
        forceOverwrite: Boolean = false,
        expectedPageCount: Int = 0,
        refreshedPages: MutableSet<Int>? = null,
        cached: Illust? = null,
    ) {
        val snapshot = cached?.takeIf { it.id == illustId }
        val initial = snapshot?.toPages().orEmpty()
        val expected = maxOf(expectedPageCount, snapshot?.page_count ?: 0, 1)
        val resolved: Illust
        val pages: List<IllustPageInfo>
        if (snapshot != null && initial.size >= expected && initial.all { !it.originalUrl.isNullOrBlank() }) {
            resolved = snapshot
            pages = initial
        } else {
            resolved = pixivRepository.api.getIllust(illustId).illust?.takeIf { it.id == illustId }
                ?: error(context.getString(CoreR.string.core_illust_work_not_found))
            pages = resolved.toPages()
        }
        if (pages.isEmpty()) error(context.getString(CoreR.string.core_illust_page_no_image))
        val exportConfig = configProvider.current()
        // 批量重下时保留已发布的索引，整作校验成功后才交接目录，取消不能删掉旧作品。
        val keepPublished = batch != null &&
            downloadEntryDao.get("illust", resolved.id)?.status == DownloadEntryEntity.STATUS_DONE

        val single = pageIndex >= 0
        val targetTotal = pages.size
        val indices = downloadPages(pages.size, maxOf(expected, resolved.page_count), pageIndex.takeIf { single })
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
