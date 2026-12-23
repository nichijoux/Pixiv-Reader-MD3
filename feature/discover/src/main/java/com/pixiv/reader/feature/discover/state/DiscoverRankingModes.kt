package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.feature.discover.R as DiscoverR

internal val PERIOD_MODES = listOf(
    RankingModeInfo(DiscoverR.string.ranking_generic_day, "day"),
    RankingModeInfo(DiscoverR.string.ranking_generic_week, "week"),
    RankingModeInfo(DiscoverR.string.ranking_generic_month, "month"),
)

// 常规日/周/月榜不收录 AI 作品（illust_ai_type 恒为 1），无法客户端过滤，必须走专用 day_ai。
internal val AI_MODES = listOf(
    RankingModeInfo(DiscoverR.string.ranking_generic_day, "day_ai"),
)
