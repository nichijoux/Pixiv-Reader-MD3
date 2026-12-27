package com.pixiv.reader.desktop

import com.pixiv.reader.core.network.fanbox.*

/** 不依赖站点会话，验证空态、受限内容、正文和回复的分支。 */
internal class FixtureFanboxSource : FanboxSource {
    var active = false
    var failOnce: String? = null
    var planReads = 0
    var lockedReads = 0
    private val artist = FanboxActor("125", "Hana", "fixture")
    private val entry = FanboxPostPreview(
        "701", "小镇散步", "hana", artist, "2026-08-03T09:30:00", 0,
        false, false, "", "分享今天的速写", listOf("速写"), 19, 2,
    )
    private val restricted = entry.copy(
        id = "702", title = "夏日画集", isRestricted = true, feeRequired = 300, excerpt = "不可显示的摘要",
    )
    private val unavailable = entry.copy(id = "703", title = "给读者的信")

    override suspend fun posts(cursor: String?) =
        if (active) FanboxFeedPage(listOf(entry, restricted, unavailable), null) else null
    override suspend fun creators() = listOf(
        FanboxCreatorPreview("hana", artist, "记录旅途与生活", "插画", true, true, false, listOf("fixture")),
    )
    override suspend fun article(postId: String) = when (postId) {
        failOnce -> {
            failOnce = null
            error("首次读取正文失败")
        }
        restricted.id -> {
            lockedReads++
            FanboxArticle(restricted, listOf(FanboxSection.Paragraph("不可显示的正文")), false)
        }
        unavailable.id -> FanboxArticle(unavailable, emptyList(), true)
        else -> FanboxArticle(entry, listOf(
            FanboxSection.Header("绘画日记"),
            FanboxSection.Image("https://downloads.fanbox.cc/walk.png?sample=1", null, 960, 120),
            FanboxSection.Paragraph("春日的小镇，美好而安静。", boldSpans = listOf(FanboxSpan(0, 5))),
        ), false)
    }
    override suspend fun plans(creator: String): List<FanboxPlanPreview> {
        if (++planReads == 1) error("首次读取失败")
        return listOf(FanboxPlanPreview("月刊", "每月特辑", 300))
    }
    override suspend fun replies(postId: String): List<FanboxCommentPreview>? =
        if (postId == restricted.id) null else listOf(FanboxCommentPreview(artist, "早安！", null,
            listOf(FanboxCommentPreview(artist, "晚安！", null))))
}
