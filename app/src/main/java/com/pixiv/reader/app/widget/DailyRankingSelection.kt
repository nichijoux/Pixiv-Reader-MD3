package com.pixiv.reader.app.widget

import com.pixiv.api.model.Illust

internal data class WidgetRankingItem(val illust: Illust, val rank: Int, val coverUrl: String)

internal fun selectWidgetRanking(
    illusts: List<Illust>,
    hideAi: Boolean,
    blockedUsers: Set<Long>,
    blockedWorks: Set<String>,
    limit: Int = 20,
): List<WidgetRankingItem> = illusts.asSequence().mapIndexedNotNull { index, illust ->
    if (illust.isR18() || (hideAi && illust.isAi()) ||
        (illust.user?.id ?: 0L) in blockedUsers || "illust:${illust.id}" in blockedWorks
    ) return@mapIndexedNotNull null
    val url = illust.image_urls?.large?.takeIf(String::isNotBlank)
        ?: illust.image_urls?.medium?.takeIf(String::isNotBlank)
        ?: return@mapIndexedNotNull null
    WidgetRankingItem(illust, index + 1, url)
}.take(limit).toList()
