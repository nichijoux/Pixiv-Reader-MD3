package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.format.IllustFileNameTemplate

data class IllustDownloadConfig(
    val folderByAuthor: Boolean = false,
    val fileNameTemplate: String = IllustFileNameTemplate.DEFAULT,
)

/** 下载模块由 app 注入用户设置，避免直接依赖偏好存储。 */
interface IllustDownloadConfigProvider {
    suspend fun current(): IllustDownloadConfig
}
