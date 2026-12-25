package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.common.download.matchesDownloadQuery
import com.pixiv.reader.core.database.entity.DownloadEntryEntity

internal fun DownloadEntryEntity.matchesDownloadQuery(query: String): Boolean {
    if (matchesDownloadQuery(query, title, authorName, authorId, seriesTitle)) return true
    val payload = payloadJson ?: return false
    if (targetType != "novel") return false
    // 转义文本须先解码才能搜索，例如旧备份中的 Unicode 转义。
    if ('\\' !in payload && !payload.contains(query, ignoreCase = true)) return false
    val card = restoreNovelCardData(payload, fallbackId = targetId, fallbackTitle = title, fallbackCoverUrl = coverUrl)
    return matchesDownloadQuery(query, card.title, card.authorName, card.authorId, card.seriesTitle)
}
