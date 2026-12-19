package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.database.entity.DownloadEntryEntity

internal fun DownloadEntryEntity.matchesDownloadQuery(query: String): Boolean {
    if (query.isEmpty() || title?.contains(query, ignoreCase = true) == true ||
        authorName?.contains(query, ignoreCase = true) == true || authorId?.toString() == query
    ) return true
    val payload = payloadJson ?: return false
    if (targetType != "novel") return false
    // 转义文本须先解码才能搜索，例如旧备份中的 Unicode 转义。
    if ('\\' !in payload && !payload.contains(query, ignoreCase = true)) return false
    val card = restoreNovelCardData(payload, fallbackId = targetId, fallbackTitle = title, fallbackCoverUrl = coverUrl)
    return card.title.contains(query, ignoreCase = true) || card.authorName.contains(query, ignoreCase = true)
}
