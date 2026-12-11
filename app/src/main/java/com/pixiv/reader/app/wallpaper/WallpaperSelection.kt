package com.pixiv.reader.app.wallpaper

import com.pixiv.api.model.Illust

internal data class WallpaperCandidate(
    val illustId: Long,
    val imageUrl: String,
)

/**
 * 筛选适合壁纸的候选插画：排除 R-18、动图、已屏蔽作品/画师及上一张已用壁纸，
 * 优先匹配设备方向（竖屏优先高图、横屏优先宽图），无同向图时平滑回退安全图池。
 */
internal fun selectWallpaperCandidate(
    illusts: List<Illust>,
    preferPortrait: Boolean,
    hideAi: Boolean,
    blockedUsers: Set<Long>,
    blockedWorks: Set<String>,
    lastAppliedId: Long = 0L,
): WallpaperCandidate? {
    val safePool = illusts.asSequence()
        .filter { illust ->
            !illust.isR18() &&
                !illust.isGif() &&
                (!hideAi || !illust.isAi()) &&
                (illust.user?.id ?: 0L) !in blockedUsers &&
                "illust:${illust.id}" !in blockedWorks
        }
        .mapNotNull { illust ->
            val url = illust.meta_single_page?.original_image_url?.takeIf(String::isNotBlank)
                ?: illust.meta_pages?.firstOrNull()?.image_urls?.original?.takeIf(String::isNotBlank)
                ?: illust.image_urls?.large?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            illust to url
        }
        .toList()

    if (safePool.isEmpty()) return null

    val orientationMatched = safePool.filter { (illust, _) ->
        if (illust.width <= 0 || illust.height <= 0) {
            false
        } else if (preferPortrait) {
            illust.height >= illust.width
        } else {
            illust.width >= illust.height
        }
    }
    val preferredPool = orientationMatched.ifEmpty { safePool }
    val fresh = preferredPool.firstOrNull { (illust, _) -> illust.id != lastAppliedId }
        ?: safePool.firstOrNull { (illust, _) -> illust.id != lastAppliedId }
        ?: preferredPool.first()

    return WallpaperCandidate(illustId = fresh.first.id, imageUrl = fresh.second)
}
