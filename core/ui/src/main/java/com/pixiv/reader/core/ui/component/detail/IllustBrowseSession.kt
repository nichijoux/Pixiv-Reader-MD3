package com.pixiv.reader.core.ui.component.detail

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.ui.component.actions.CardBlockRules

fun Illust.previewHeroSeed(): HeroSeed? {
    val cover = cardCoverUrl(ThumbImageQuality.LARGE) ?: return null
    return HeroSeed(cover, coverAspectRatio(width, height), title, user?.name)
}

/**
 * 进程级一次性横滑上下文暂存（仅主线程使用）。
 * 列表卡片点击进入全屏详情前调 [publish] 写入当前可见作品列表，
 * 详情路由首组合调 [consumeFor] 一次性取走并绑定到该路由实例，深链/单作品入口自动退化为单页。
 */
object IllustBrowseSessionStore {

    private const val MAX_SESSION_ITEMS = 200

    private var pendingTargetId: Long? = null
    private var pendingSession: IllustBrowseSession? = null

    internal fun publish(
        illusts: List<Illust>,
        clickedId: Long,
        rules: CardBlockRules = CardBlockRules.Empty,
    ) {
        if (illusts.size <= 1) {
            clear()
            return
        }
        val window = ArrayDeque<Illust>(MAX_SESSION_ITEMS)
        val seen = HashSet<Long>()
        var rawIndex = -1
        for (illust in illusts) {
            // 屏蔽项不参与窗口计数，也不能留下供相邻页预览的封面。
            if (illust.id <= 0L || rules.blocks(illust) || !seen.add(illust.id)) continue
            if (illust.id == clickedId) rawIndex = seen.size - 1
            if (window.size == MAX_SESSION_ITEMS) window.removeFirst()
            window.addLast(illust)
            // 点击项右侧已够半窗后，后续作品不再影响窗口位置。
            if (rawIndex >= 0 && seen.size >= rawIndex + MAX_SESSION_ITEMS / 2 &&
                window.size == MAX_SESSION_ITEMS
            ) break
        }
        if (rawIndex < 0 || window.size <= 1) {
            clear()
            return
        }
        val adjustedStart = seen.size - window.size
        val ids = window.map { it.id }
        val seeds = HashMap<Long, HeroSeed>(window.size)
        for (illust in window) {
            seeds[illust.id] = illust.previewHeroSeed() ?: continue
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
