package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.ranking.state.withLabels
import com.pixiv.reader.shared.resources.*

val ILLUST_MODES = RankingBoard.ILLUST.withLabels(
    Res.string.artwork_ranking_day,
    Res.string.artwork_ranking_week,
    Res.string.artwork_ranking_month,
    Res.string.illust_ranking_male,
    Res.string.illust_ranking_female,
    Res.string.artwork_ranking_rookie,
    Res.string.artwork_ranking_r18,
)

val MANGA_MODES = RankingBoard.MANGA.withLabels(
    Res.string.artwork_ranking_day,
    Res.string.artwork_ranking_week,
    Res.string.artwork_ranking_month,
    Res.string.artwork_ranking_rookie,
    Res.string.artwork_ranking_r18,
)
