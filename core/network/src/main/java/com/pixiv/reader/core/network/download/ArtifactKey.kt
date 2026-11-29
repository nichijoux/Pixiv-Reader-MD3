package com.pixiv.reader.core.network.download

/** 统一产物认领键：所有下载入口（单图/查看器/重试/批次）共用同一键实现互斥与去重。 */
object ArtifactKey {

    fun illust(illustId: Long): String = "illust:$illustId"

    fun ugoira(illustId: Long, format: String): String = "ugoira:$illustId:$format"

    fun ugoiraFramesLock(illustId: Long): String = "ugoira_frames:$illustId"

    fun novel(novelId: Long, format: String, scopeKey: String = ""): String =
        "novel:$novelId:$format:$scopeKey"

    fun fromEntry(
        targetType: String,
        targetId: Long,
        format: String = "",
        scopeKey: String = "",
    ): String = when (targetType) {
        "illust" -> illust(targetId)
        "ugoira" -> ugoira(targetId, format)
        "novel" -> novel(targetId, format, scopeKey)
        else -> "$targetType:$targetId:$format:$scopeKey"
    }
}
