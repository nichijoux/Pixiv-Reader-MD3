package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.download.DownloadTarget

/** 统一产物认领键：所有下载入口（单图/查看器/重试/批次）共用同一键实现互斥与去重。 */
object ArtifactKey {

    fun illust(illustId: Long, scope: String = ""): String =
        if (scope.isEmpty()) "illust:$illustId" else "illust:$illustId:$scope"

    // 单页与整作各自排队，但共用私有源文件和相册回执。
    fun illustFiles(illustId: Long) = "illust_files:$illustId"

    fun ugoira(illustId: Long, format: String): String = "ugoira:$illustId:$format"

    fun ugoiraFramesLock(illustId: Long): String = "ugoira_frames:$illustId"

    fun novel(novelId: Long, format: String, scopeKey: String = ""): String =
        "novel:$novelId:$format:$scopeKey"

    fun claims(target: DownloadTarget, deleting: Boolean = false): List<String> {
        val key = fromEntry(target.type, target.id, target.format, target.scope)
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
    ): String = when (targetType) {
        "illust" -> illust(targetId, scopeKey)
        "ugoira" -> ugoira(targetId, format)
        "novel" -> novel(targetId, format, scopeKey)
        else -> "$targetType:$targetId:$format:$scopeKey"
    }
}
