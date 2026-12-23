package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.shared.resources.*

val ILLUST_MODES = listOf(
    RankingModeInfo(Res.string.artwork_ranking_day, "day"),
    RankingModeInfo(Res.string.artwork_ranking_week, "week"),
    RankingModeInfo(Res.string.artwork_ranking_month, "month"),
    RankingModeInfo(Res.string.illust_ranking_male, "day_male"),
    RankingModeInfo(Res.string.illust_ranking_female, "day_female"),
    RankingModeInfo(Res.string.artwork_ranking_rookie, "week_rookie"),
    RankingModeInfo(Res.string.artwork_ranking_r18, "day_r18"),
)

val MANGA_MODES = listOf(
    RankingModeInfo(Res.string.artwork_ranking_day, "day_manga"),
    RankingModeInfo(Res.string.artwork_ranking_week, "week"),
    RankingModeInfo(Res.string.artwork_ranking_month, "month"),
    RankingModeInfo(Res.string.artwork_ranking_rookie, "week_rookie"),
    RankingModeInfo(Res.string.artwork_ranking_r18, "day_r18"),
)
