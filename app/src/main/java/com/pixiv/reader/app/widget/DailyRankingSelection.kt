package com.pixiv.reader.app.widget

import com.pixiv.api.model.Illust
import com.pixiv.api.model.Tag
import com.pixiv.reader.core.common.config.matchesBlock
import com.pixiv.reader.core.datastore.DeviceSettings

internal data class WidgetRankingItem(val illust: Illust, val rank: Int, val coverUrl: String)

internal fun DeviceSettings.widgetSelection() = values.widgetSource to values.feedFilter(local).withoutNovelLanguage()

internal fun selectWidgetRanking(
    illusts: List<Illust?>,
    hideAi: Boolean,
    blockedUsers: Set<Long>,
    blockedWorks: Set<String>,
    limit: Int = 20,
    mutedTags: Set<String> = emptySet(),
): List<WidgetRankingItem> = illusts.asSequence().mapIndexedNotNull { index, illust ->
    if (illust == null || illust.visible == false || illust.isR18() || hideAi && illust.isAi()) return@mapIndexedNotNull null
    if (matchesBlock<Tag?>(
            illust.is_muted == true, "illust:${illust.id}", illust.user?.id, illust.tags.orEmpty(),
            blockedWorks, blockedUsers, mutedTags, normalized = true,
        ) { it?.displayName }
    ) return@mapIndexedNotNull null
    val url = illust.image_urls?.large?.takeIf(String::isNotBlank)
        ?: illust.image_urls?.medium?.takeIf(String::isNotBlank)
        ?: return@mapIndexedNotNull null
    WidgetRankingItem(illust, index + 1, url)
}.take(limit).toList()
