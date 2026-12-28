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
        val originals = resolveOriginals(
            cached = cached?.takeIf { it.id == illustId },
            expectedCount = expectedPageCount,
            selected = pageIndex.takeIf { it >= 0 },
            count = Illust::page_count,
            pages = Illust::toPages,
            url = IllustPageInfo::originalUrl,
        ) {
            pixivRepository.api.getIllust(illustId).illust?.takeIf { it.id == illustId }
                ?: error(context.getString(CoreR.string.core_illust_work_not_found))
        }
        val config = configProvider.current()
        claims.withClaim(ArtifactKey.illustFiles(illustId), waitForRelease = true) {
            executeDownload(
                checkOwner = ::ensureDownloadActive,
                // 批量重下时保留已发布的索引，整作校验成功后才交接目录。
                prepare = {
                    batch != null && downloadEntryDao.get("illust", illustId)?.status == DownloadEntryEntity.STATUS_DONE
                },
                transfer = { keepPublished ->
                    var entry: DownloadEntryEntity? = null
                    originals.download(active = ::ensureDownloadActive) { part, page ->
                        entry = downloadPage(
                            originals.work, page, part, scopeKey, keepPublished, batch?.id, forceOverwrite,
                            refreshedPages, config, entry,
                        )
                    }
                    requireNotNull(entry).also { check(it.status == DownloadEntryEntity.STATUS_DONE) }
                },
                confirm = { _, entry ->
                    if (batch != null) batch.commit(entry) else downloadEntryDao.upsert(entry)
                },
            ).getOrThrow()
        }
    }

    private suspend fun downloadPage(
        illust: Illust,
        page: IllustPageInfo,
        part: OriginalPage,
        scopeKey: String,
        keepPublished: Boolean,
        activeBatchId: Long?,
        forceOverwrite: Boolean,
        refreshedPages: MutableSet<Int>?,
        exportConfig: IllustDownloadConfig,
        previous: DownloadEntryEntity?,
    ): DownloadEntryEntity {
        val index = part.index
        val total = part.total
        val url = page.originalUrl?.takeIf(String::isNotBlank)
            ?: error(context.getString(CoreR.string.core_illust_page_no_image))
        val dir = File(context.filesDir, "Downloads/pixiv_${illust.id}")

        // 整作只建立一次快照。替换父行会级联删除独立进度，页间只更新进度表。
        val baseEntry = previous ?: DownloadEntryEntity(
            targetId = illust.id,
            targetType = IllustDownloadWorker.TARGET_TYPE,
            scopeKey = scopeKey,
            title = illust.title.orEmpty(),
            coverUrl = illust.bestCoverUrl,
            localPath = dir.path,
            status = DownloadEntryEntity.STATUS_DOWNLOADING,
            progress = part.start,
            pageCount = total,
            width = illust.width,
            height = illust.height,
            payloadJson = DownloadQueue.withPageIndex(illust.snapshotPayload(), index.takeIf { part.single }),
            activeBatchId = activeBatchId,
            authorId = illust.user?.id?.takeIf { it > 0L },
            authorName = illust.user?.name,
        )
        if (previous == null) {
            dir.mkdirs()
            if (!keepPublished) downloadEntryDao.upsert(baseEntry)
        }

        var lastWritten = part.start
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
                val overall = part.percent(done, totalBytes)
                val now = System.currentTimeMillis()
                if (overall - lastWritten >= 1 && (now - lastWriteAt >= PROGRESS_THROTTLE_MS || overall == part.end)) {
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
        ensureDownloadActive()
        if (!part.last) {
            // 已落盘页和未知长度响应可能没有末次字节回调。
            if (!keepPublished && lastWritten < part.end) {
                downloadEntryDao.updateProgress(
                    baseEntry.targetType, illust.id, baseEntry.format, part.end, scopeKey, activeBatchId,
                )
            }
            return baseEntry
        }
        val (fileWidth, fileHeight) = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, opts)
            opts.outWidth to opts.outHeight
        }.getOrElse { 0 to 0 }

        if (!part.single) {
            val integrity = DownloadIntegrityChecker.checkIllustDir(dir, total)
            if (integrity != IntegrityResult.COMPLETE) {
                error("illust integrity check failed ($integrity) for illust=${illust.id} pages=$total")
            }
        }
        ensureDownloadActive()
        return baseEntry.copy(
            status = DownloadEntryEntity.STATUS_DONE,
            progress = part.end,
            width = if (page.width > 0) page.width else fileWidth.takeIf { it > 0 } ?: illust.width,
            height = if (page.height > 0) page.height else fileHeight.takeIf { it > 0 } ?: illust.height,
            activeBatchId = null,
            updatedAt = System.currentTimeMillis(),
        )
    }

    private companion object {
        const val PROGRESS_THROTTLE_MS = 300L
    }
}
