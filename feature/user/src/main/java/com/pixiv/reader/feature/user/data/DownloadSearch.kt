package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.network.model.novel
import com.pixiv.reader.core.common.download.matchesDownloadQuery
import com.pixiv.reader.core.database.entity.DownloadEntryEntity

internal fun DownloadEntryEntity.matchesDownloadQuery(query: String): Boolean {
    if (matchesDownloadQuery(query, title, authorName, authorId, seriesTitle)) return true
    val payload = payloadJson?.takeIf { targetType == "novel" } ?: return false
    // 转义文本须先解码才能搜索，例如旧备份中的 Unicode 转义。
    if ('\\' !in payload && !payload.contains(query, ignoreCase = true)) return false
    val card = StoredPayload(targetId, title, coverUrl, payload).novel()
    return matchesDownloadQuery(query, card.title, card.authorName, card.authorId, card.seriesTitle)
}
