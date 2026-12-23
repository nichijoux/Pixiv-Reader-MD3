package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.ranking.state.RankingModeInfo
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.*

val NOVEL_MODES = listOf(
    RankingModeInfo(Res.string.novel_ranking_day, "day"),
    RankingModeInfo(Res.string.novel_ranking_week, "week"),
    RankingModeInfo(Res.string.novel_ranking_male, "day_male"),
    RankingModeInfo(Res.string.novel_ranking_female, "day_female"),
    RankingModeInfo(Res.string.novel_ranking_rookie, "week_rookie"),
    RankingModeInfo(Res.string.novel_ranking_r18, "day_r18"),
)

@androidx.annotation.StringRes
fun NovelLanguageFilter.labelRes(): UiStringId = when (this) {
    NovelLanguageFilter.ALL -> Res.string.novel_ranking_filter_all
    NovelLanguageFilter.CHINESE -> Res.string.novel_ranking_filter_chinese
    NovelLanguageFilter.JAPANESE -> Res.string.novel_ranking_filter_japanese
}
