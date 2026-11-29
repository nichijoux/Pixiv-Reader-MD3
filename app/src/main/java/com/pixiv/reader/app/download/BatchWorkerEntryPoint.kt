package com.pixiv.reader.app.download

import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.network.download.BatchDownloadLauncher
import com.pixiv.reader.core.network.download.DownloadClaimRegistry
import com.pixiv.reader.core.network.download.DownloadIntegrityChecker
import com.pixiv.reader.core.network.download.DownloadRateLimiter
import com.pixiv.reader.core.network.illust.IllustWorkExecutor
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.SessionRepository
import com.pixiv.reader.feature.novel.data.NovelExporter
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** 组合根批量下载 Worker 与广播接收器入口：同时访问 core:network 与 feature:novel。 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface BatchWorkerEntryPoint {
    fun batchDownloadDao(): BatchDownloadDao
    fun downloadEntryDao(): DownloadEntryDao
    fun pixivRepository(): PixivRepository
    fun sessionRepository(): SessionRepository
    fun illustWorkExecutor(): IllustWorkExecutor
    fun novelExporter(): NovelExporter
    fun downloadClaimRegistry(): DownloadClaimRegistry
    fun downloadRateLimiter(): DownloadRateLimiter
    fun downloadIntegrityChecker(): DownloadIntegrityChecker
    fun batchDownloadLauncher(): BatchDownloadLauncher
}
