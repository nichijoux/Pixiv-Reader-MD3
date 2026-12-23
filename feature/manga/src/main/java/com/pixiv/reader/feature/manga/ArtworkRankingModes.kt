package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.feature.manga.R as MangaR

internal val ILLUST_MODES = listOf(
    RankingModeInfo(MangaR.string.artwork_ranking_day, "day"),
    RankingModeInfo(MangaR.string.artwork_ranking_week, "week"),
    RankingModeInfo(MangaR.string.artwork_ranking_month, "month"),
    RankingModeInfo(MangaR.string.illust_ranking_male, "day_male"),
    RankingModeInfo(MangaR.string.illust_ranking_female, "day_female"),
    RankingModeInfo(MangaR.string.artwork_ranking_rookie, "week_rookie"),
    RankingModeInfo(MangaR.string.artwork_ranking_r18, "day_r18"),
)

internal val MANGA_MODES = listOf(
    RankingModeInfo(MangaR.string.artwork_ranking_day, "day_manga"),
    RankingModeInfo(MangaR.string.artwork_ranking_week, "week"),
    RankingModeInfo(MangaR.string.artwork_ranking_month, "month"),
    RankingModeInfo(MangaR.string.artwork_ranking_rookie, "week_rookie"),
    RankingModeInfo(MangaR.string.artwork_ranking_r18, "day_r18"),
)
