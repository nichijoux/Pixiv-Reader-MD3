package com.pixiv.reader.app.download

import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.IllustDownloadConfigProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class IllustDownloadConfigProviderImpl @Inject constructor(
    private val userPreferences: UserPreferences,
) : IllustDownloadConfigProvider {
    override suspend fun current() = userPreferences.settings.first().imageDownload
}
