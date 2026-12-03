package com.pixiv.reader.core.ui.component.detail

import com.pixiv.api.model.Illust

/** 详情页横滑切图会话快照：携带去重后的作品 ID 列表与各作品封面种子。 */
data class IllustBrowseSession(
    val illustIds: List<Long>,
    val initialIndex: Int,
    val seeds: Map<Long, HeroSeed>,
)

/**
 * 进程级一次性横滑上下文暂存（仅主线程使用）。
 * 列表卡片点击进入全屏详情前调 [publish] 写入当前可见作品列表，
 * 详情路由首组合调 [consumeFor] 一次性取走并绑定到该路由实例，深链/单作品入口自动退化为单页。
 */
object IllustBrowseSessionStore {

    private const val MAX_SESSION_ITEMS = 200

    private var pendingTargetId: Long? = null
    private var pendingSession: IllustBrowseSession? = null

    fun publish(illusts: List<Illust>, clickedId: Long) {
        if (illusts.size <= 1) {
            clear()
            return
        }
        val unique = ArrayList<Illust>(illusts.size)
        val seen = HashSet<Long>(illusts.size)
        for (illust in illusts) {
            if (illust.id > 0L && seen.add(illust.id)) {
                unique.add(illust)
            }
        }
        val rawIndex = unique.indexOfFirst { it.id == clickedId }
        if (rawIndex < 0 || unique.size <= 1) {
            clear()
            return
        }
        // 超长列表按点击位置窗口裁剪，避免持有过大列表与种子映射
        val halfWindow = MAX_SESSION_ITEMS / 2
        val start = (rawIndex - halfWindow).coerceAtLeast(0)
        val endExclusive = (start + MAX_SESSION_ITEMS).coerceAtMost(unique.size)
        val adjustedStart = (endExclusive - MAX_SESSION_ITEMS).coerceAtLeast(0)
        val window = unique.subList(adjustedStart, endExclusive)
        val ids = window.map { it.id }
        val seeds = HashMap<Long, HeroSeed>(window.size)
        for (illust in window) {
            val coverUrl = illust.image_urls?.large
                ?: illust.image_urls?.medium
                ?: illust.image_urls?.square_medium
                ?: continue
            val ratio = if (illust.width > 0 && illust.height > 0) {
                illust.width.toFloat() / illust.height.toFloat()
            } else {
                null
            }
            seeds[illust.id] = HeroSeed(coverUrl = coverUrl, aspectRatio = ratio)
        }
        pendingTargetId = clickedId
        pendingSession = IllustBrowseSession(
            illustIds = ids,
            initialIndex = rawIndex - adjustedStart,
            seeds = seeds,
        )
    }

    fun consumeFor(illustId: Long): IllustBrowseSession? {
        if (pendingTargetId != illustId) return null
        val session = pendingSession
        pendingTargetId = null
        pendingSession = null
        return session
    }

    fun clear() {
        pendingTargetId = null
        pendingSession = null
    }
}
