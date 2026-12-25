package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.matchesBlock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class WallpaperEntry(
    val id: Long,
    val imageUrl: String,
    val width: Int,
    val height: Int,
    val author: Long,
    val adult: Boolean,
    val animated: Boolean,
    val ai: Boolean,
    val muted: Boolean = false,
    val tags: List<String> = emptyList(),
)

data class WallpaperPlan(
    val uid: Long,
    val generation: Long,
    val source: AutoWallpaperSource,
    val target: AutoWallpaperTarget,
    val interval: AutoWallpaperInterval,
    val unmeteredOnly: Boolean,
    val filters: FeedFilter,
) {
    // 加载后账号、过滤条件或网络可能已变。系统设置前由平台在最后一个可取消点复核。
    suspend fun <T : Any> rotate(
        automatic: Boolean,
        current: suspend () -> WallpaperPlan?,
        unmetered: suspend () -> Boolean,
        pick: suspend (AutoWallpaperSource) -> T?,
        apply: suspend (candidate: T, valid: suspend () -> Boolean) -> Boolean,
    ): T? {
        suspend fun valid(): Boolean {
            currentCoroutineContext().ensureActive()
            if (automatic && unmeteredOnly && !unmetered()) return false
            return current() == this
        }
        if (!valid()) return null
        val chosen = pick(source) ?: run {
            if (uid <= 0 || source == AutoWallpaperSource.DAILY_RANKING || !valid()) return null
            pick(AutoWallpaperSource.DAILY_RANKING) ?: return null
        }
        if (!valid() || !apply(chosen, ::valid)) return null
        return chosen.takeIf { current() == this }
    }
}

/** 自动壁纸始终使用全年龄静态作品。先适配屏幕方向，再避免重复上一张。 */
fun chooseWallpaper(
    entries: List<WallpaperEntry>,
    preferPortrait: Boolean,
    hideAi: Boolean,
    blockedUsers: Set<Long>,
    blockedWorks: Set<String>,
    lastAppliedId: Long,
    mutedTags: Set<String> = emptySet(),
): WallpaperEntry? {
    val previousUrls = entries.asSequence().filter { lastAppliedId > 0 && it.id == lastAppliedId }.map { it.imageUrl }.toSet()
    var different: WallpaperEntry? = null
    var repeated: WallpaperEntry? = null
    for (entry in entries) {
        if (entry.id <= 0 || entry.imageUrl.isBlank() || entry.adult || entry.animated || (hideAi && entry.ai)) continue
        if (matchesBlock(entry.muted, "illust:${entry.id}", entry.author, entry.tags,
                blockedWorks, blockedUsers, mutedTags, normalized = true) { it }) continue
        val matches = entry.width > 0 && entry.height > 0 &&
            if (preferPortrait) entry.height >= entry.width else entry.width >= entry.height
        if (entry.id == lastAppliedId || entry.imageUrl in previousUrls) {
            if (repeated == null || matches && entry.id == lastAppliedId) repeated = entry
        } else {
            if (matches) return entry
            if (different == null) different = entry
        }
    }
    return different ?: repeated
}
