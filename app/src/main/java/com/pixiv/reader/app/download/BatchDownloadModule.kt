package com.pixiv.reader.app.download

import com.pixiv.reader.core.download.BatchDownloadLauncher
import com.pixiv.reader.core.download.BatchDownloadLauncherImpl
import com.pixiv.reader.core.download.IllustDownloadConfigProvider
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.download.IllustDownloadLauncher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BatchDownloadModule {
    @Binds
    abstract fun bindIllustDownloads(impl: IllustDownloadEnqueuer): IllustDownloadLauncher

    @Binds
    @Singleton
    abstract fun bindBatchDownloadLauncher(impl: BatchDownloadLauncherImpl): BatchDownloadLauncher

    @Binds
    @Singleton
    abstract fun bindIllustDownloadConfigProvider(
        impl: IllustDownloadConfigProviderImpl,
    ): IllustDownloadConfigProvider
}
