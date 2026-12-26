package com.pixiv.reader.core.download

// 由 app 注入偏好，下载模块只依赖快照。
interface IllustDownloadConfigProvider {
    suspend fun current(): IllustDownloadConfig
}
