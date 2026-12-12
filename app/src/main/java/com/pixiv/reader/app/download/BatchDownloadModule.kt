package com.pixiv.reader.app.download

import com.pixiv.reader.core.network.download.BatchDownloadLauncher
import com.pixiv.reader.core.network.download.IllustDownloadConfigProvider
import com.pixiv.reader.core.network.download.IllustDownloadEnqueuer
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
