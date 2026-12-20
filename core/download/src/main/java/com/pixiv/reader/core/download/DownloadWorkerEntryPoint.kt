package com.pixiv.reader.core.download

import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DownloadWorkerEntryPoint {
    fun downloadCoordinator(): DownloadCoordinator
    fun downloadAccountGuard(): DownloadAccountGuard
    fun pixivRepository(): PixivRepository
    fun illustWorkExecutor(): IllustWorkExecutor
    fun downloadEntryDao(): DownloadEntryDao
    fun ugoiraExporter(): UgoiraExporter
    fun downloadClaimRegistry(): DownloadClaimRegistry
}
