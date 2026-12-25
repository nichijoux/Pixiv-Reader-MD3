package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.ranking.state.withLabels
import com.pixiv.reader.shared.resources.*

val PERIOD_MODES = RankingBoard.ERA.withLabels(
    Res.string.ranking_generic_day,
    Res.string.ranking_generic_week,
    Res.string.ranking_generic_month,
)

// 常规日/周/月榜不收录 AI 作品（illust_ai_type 恒为 1），无法客户端过滤，必须走专用 day_ai。
val AI_MODES = RankingBoard.AI.withLabels(
    Res.string.ranking_generic_day,
)
