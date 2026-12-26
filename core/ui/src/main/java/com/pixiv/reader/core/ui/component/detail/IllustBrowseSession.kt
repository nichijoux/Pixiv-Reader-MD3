package com.pixiv.reader.core.ui.component.detail

import com.pixiv.reader.core.ui.component.actions.blocks
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.ui.component.actions.CardBlockRules

fun Illust.previewHeroSeed() =
    previewSeed(cardCoverUrl(ThumbImageQuality.LARGE), width, height, title, user?.name)

/**
 * 进程级一次性横滑上下文暂存（仅主线程使用）。
 * 列表卡片点击进入全屏详情前调 [publish] 写入当前可见作品列表，
 * 详情路由首组合调 [consumeFor] 一次性取走并绑定到该路由实例，深链/单作品入口自动退化为单页。
 */
object IllustBrowseSessionStore {

    private const val MAX_SESSION_ITEMS = 200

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
        val window = illusts.browseWindow(clickedId, MAX_SESSION_ITEMS) { work ->
            work.id.takeIf { it > 0L && !rules.blocks(work) }
        }
        if (window.size <= 1) {
            clear()
            return
        }
        val ids = window.map { it.id }
        val seeds = HashMap<Long, HeroSeed>(window.size)
        for (illust in window) {
            seeds[illust.id] = illust.previewHeroSeed() ?: continue
        }
        pendingSession = IllustBrowseSession(
            illustIds = ids,
            initialIndex = ids.indexOf(clickedId),
            seeds = seeds,
        )
    }

    fun consumeFor(illustId: Long): IllustBrowseSession? {
        val session = pendingSession ?: return null
        if (session.illustIds.getOrNull(session.initialIndex) != illustId) return null
        clear()
        return session
    }

    fun clear() {
        pendingSession = null
    }
}
