package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.SessionRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface BatchWorkerEntryPoint {
    fun batchDownloadDao(): BatchDownloadDao
    fun downloadEntryDao(): DownloadEntryDao
    fun pixivRepository(): PixivRepository
    fun sessionRepository(): SessionRepository
    fun illustWorkExecutor(): IllustWorkExecutor
    fun batchNovelExporter(): BatchNovelExporter
    fun downloadClaimRegistry(): DownloadClaimRegistry
    fun downloadStorage(): DownloadStorage
    fun downloadRateLimiter(): DownloadRateLimiter
    fun downloadIntegrityChecker(): DownloadIntegrityChecker
    fun batchDownloadLauncher(): BatchDownloadLauncherImpl
}
