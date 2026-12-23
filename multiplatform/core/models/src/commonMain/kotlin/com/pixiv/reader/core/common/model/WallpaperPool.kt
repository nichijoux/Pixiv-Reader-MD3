package com.pixiv.reader.core.common.model

data class WallpaperEntry(
    val id: Long,
    val imageUrl: String,
    val width: Int,
    val height: Int,
    val author: Long,
    val adult: Boolean,
    val animated: Boolean,
    val ai: Boolean,
)

/** 自动壁纸始终使用全年龄静态作品。先适配屏幕方向，再避免重复上一张。 */
fun chooseWallpaper(
    entries: List<WallpaperEntry>,
    preferPortrait: Boolean,
    hideAi: Boolean,
    blockedUsers: Set<Long>,
    blockedWorks: Set<String>,
    lastAppliedId: Long,
): WallpaperEntry? {
    val safePool = entries.filter {
        !it.adult && !it.animated && (!hideAi || !it.ai) && it.author !in blockedUsers &&
            "illust:${it.id}" !in blockedWorks && it.imageUrl.isNotBlank()
    }
    val matched = safePool.filter {
        it.width > 0 && it.height > 0 && if (preferPortrait) it.height >= it.width else it.width >= it.height
    }
    val preferred = matched.ifEmpty { safePool }
    return preferred.firstOrNull { it.id != lastAppliedId }
        ?: safePool.firstOrNull { it.id != lastAppliedId }
        ?: preferred.firstOrNull()
}
