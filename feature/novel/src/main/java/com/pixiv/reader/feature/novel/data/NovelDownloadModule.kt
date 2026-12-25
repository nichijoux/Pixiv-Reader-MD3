package com.pixiv.reader.feature.novel.data

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.download.BatchNovelExporter
import com.pixiv.reader.core.download.DownloadCoordinator
import com.pixiv.reader.core.download.NovelRetryRequestFactory
import com.pixiv.reader.core.network.novel.NovelDownloadLauncher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object NovelDownloadModule {
    @Provides
    fun provideNovelRetryFactory(): NovelRetryRequestFactory = NovelExportQueue

    @Provides
    fun provideBatchNovelExporter(exporter: NovelExporter) = BatchNovelExporter { novelId, name, batchId ->
        val format = NovelExportFormat.entries.firstOrNull { it.name == name } ?: NovelExportFormat.EPUB
        exporter.exportResumable(novelId, format, activeBatchId = batchId).getOrThrow()
    }

    @Provides
    fun provideNovelDownloadLauncher(downloads: DownloadCoordinator) = NovelDownloadLauncher {
        novel: Novel, seriesId, ids, name, ownerUid ->
        val format = NovelExportFormat.valueOf(name)
        val entry = NovelExportQueue.pendingEntry(
            novelId = novel.id,
            seriesId = seriesId,
            chapterIds = ids,
            format = format,
            title = if ((seriesId ?: 0L) > 0L) novel.series?.title ?: novel.title else novel.title,
            coverUrl = novel.image_urls?.medium ?: novel.image_urls?.square_medium,
            seriesTitle = novel.series?.title,
            authorName = novel.user?.name,
            authorAvatarUrl = novel.user?.profile_image_urls?.best(),
            wordCount = novel.text_length ?: 0,
            favoriteCount = novel.total_bookmarks ?: 0,
            publishDate = novel.create_date,
        )
        val request = NovelExportQueue.buildRequest(ownerUid, novel.id, seriesId, ids, format)
        entry.scopeKey.takeIf { downloads.enqueue(entry, request) }
    }
}
