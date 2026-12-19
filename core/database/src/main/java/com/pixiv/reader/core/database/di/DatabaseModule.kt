package com.pixiv.reader.core.database.di

import android.content.Context
import androidx.room.Room
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadListDao
import com.pixiv.reader.core.database.dao.FeedSnapshotDao
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.dao.SearchHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PixivDatabase =
        open(context, "pixiv_reader.db")

    internal fun open(context: Context, name: String): PixivDatabase =
        Room.databaseBuilder(context, PixivDatabase::class.java, name)
            // 保留完整迁移链，缺失迁移时不得静默清库。
            .addMigrations(
                PixivDatabase.MIGRATION_1_2,
                PixivDatabase.MIGRATION_2_3,
                PixivDatabase.MIGRATION_3_4,
                PixivDatabase.MIGRATION_4_5,
                PixivDatabase.MIGRATION_5_6,
                PixivDatabase.MIGRATION_6_7,
                PixivDatabase.MIGRATION_7_8,
                PixivDatabase.MIGRATION_8_9,
                PixivDatabase.MIGRATION_9_10,
            )
            .build()

    @Provides
    fun provideReadingProgressDao(db: PixivDatabase): ReadingProgressDao = db.readingProgressDao()

    @Provides
    fun provideBrowseHistoryDao(db: PixivDatabase): BrowseHistoryDao = db.browseHistoryDao()

    @Provides
    fun provideDownloadEntryDao(db: PixivDatabase): DownloadEntryDao = db.downloadEntryDao()

    @Provides
    fun provideDownloadListDao(db: PixivDatabase): DownloadListDao = db.downloadListDao()

    @Provides
    fun provideSearchHistoryDao(db: PixivDatabase): SearchHistoryDao = db.searchHistoryDao()

    @Provides
    fun provideReadLaterDao(db: PixivDatabase): ReadLaterDao = db.readLaterDao()

    @Provides
    fun provideFeedSnapshotDao(db: PixivDatabase): FeedSnapshotDao = db.feedSnapshotDao()

    @Provides
    fun provideBatchDownloadDao(db: PixivDatabase): BatchDownloadDao = db.batchDownloadDao()
}
