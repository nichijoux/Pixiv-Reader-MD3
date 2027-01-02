package com.pixiv.reader.app.wallpaper

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.WallpaperEntry
import com.pixiv.reader.core.common.model.chooseWallpaper

internal data class WallpaperCandidate(
    val illustId: Long,
    val imageUrl: String,
)

/**
 * 筛选适合壁纸的候选插画：排除 R-18、动图、已屏蔽作品/画师及上一张已用壁纸，
 * 优先匹配设备方向（竖屏优先高图、横屏优先宽图），无同向图时平滑回退安全图池。
 */
internal fun selectWallpaperCandidate(
    illusts: List<Illust?>,
    preferPortrait: Boolean,
    hideAi: Boolean,
    blockedUsers: Set<Long>,
    blockedWorks: Set<String>,
    lastAppliedId: Long = 0L,
    mutedTags: Set<String> = emptySet(),
): WallpaperCandidate? {
    val entries = illusts.mapNotNull { illust ->
        if (illust == null || illust.visible == false) return@mapNotNull null
        val url = illust.meta_single_page?.original_image_url?.takeIf(String::isNotBlank)
            ?: illust.meta_pages?.firstOrNull()?.image_urls?.original?.takeIf(String::isNotBlank)
            ?: illust.image_urls?.large?.takeIf(String::isNotBlank)
            ?: return@mapNotNull null
        WallpaperEntry(
            id = illust.id, imageUrl = url, width = illust.width, height = illust.height,
            author = illust.user?.id ?: 0L, adult = illust.isR18(), animated = illust.isGif(), ai = illust.isAi(),
            muted = illust.is_muted == true, tags = illust.tags.orEmpty().filterNotNull().mapNotNull { it.displayName },
        )
    }
    val fresh = chooseWallpaper(entries, preferPortrait, hideAi, blockedUsers, blockedWorks, lastAppliedId, mutedTags)
        ?: return null
    return WallpaperCandidate(illustId = fresh.id, imageUrl = fresh.imageUrl)
}
