package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.common.format.IllustFileNameTemplate

data class IllustDownloadConfig(
    val folderByAuthor: Boolean = false,
    val fileNameTemplate: String = IllustFileNameTemplate.DEFAULT,
)

/** 屏蔽 core:network 对 core:datastore 的反向依赖，由 app 层绑定实现。 */
interface IllustDownloadConfigProvider {
    suspend fun current(): IllustDownloadConfig
}
