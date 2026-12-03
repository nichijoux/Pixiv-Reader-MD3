package com.pixiv.reader.app.download

import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.download.IllustDownloadConfig
import com.pixiv.reader.core.network.download.IllustDownloadConfigProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class IllustDownloadConfigProviderImpl @Inject constructor(
    private val userPreferences: UserPreferences,
) : IllustDownloadConfigProvider {
    override suspend fun current(): IllustDownloadConfig = IllustDownloadConfig(
        folderByAuthor = userPreferences.illustFolderByAuthor.first(),
        fileNameTemplate = userPreferences.illustFileNameTemplate.first(),
    )
}
