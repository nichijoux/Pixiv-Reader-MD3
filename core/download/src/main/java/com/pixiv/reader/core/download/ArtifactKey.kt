package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.download.DownloadTarget

/** 统一产物认领键：所有下载入口（单图/查看器/重试/批次）共用同一键实现互斥与去重。 */
object ArtifactKey {

    fun illust(illustId: Long, scope: String = ""): String =
        DownloadTarget("illust", illustId, "", scope).artifactKey

    // 单页与整作各自排队，但共用私有源文件和相册回执。
    fun illustFiles(illustId: Long) = "illust_files:$illustId"

    fun ugoira(illustId: Long, format: String): String = DownloadTarget("ugoira", illustId, format, "").artifactKey

    fun ugoiraFramesLock(illustId: Long): String = "ugoira_frames:$illustId"

    fun novel(novelId: Long, format: String, scopeKey: String = ""): String =
        DownloadTarget("novel", novelId, format, scopeKey).artifactKey

    fun claims(target: DownloadTarget, deleting: Boolean = false): List<String> {
        val key = target.artifactKey
        return when {
            target.type == "ugoira" -> listOf(key, ugoiraFramesLock(target.id))
            deleting && target.type == "illust" -> listOf(key, illustFiles(target.id))
            else -> listOf(key)
        }
    }

    fun fromEntry(
        targetType: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
    ): String = DownloadTarget(targetType, targetId, format, scopeKey).artifactKey
}
