package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.ranking.state.withLabels
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.*

val NOVEL_MODES = RankingBoard.NOVEL.withLabels(
    Res.string.novel_ranking_day,
    Res.string.novel_ranking_week,
    Res.string.novel_ranking_male,
    Res.string.novel_ranking_female,
    Res.string.novel_ranking_rookie,
    Res.string.novel_ranking_r18,
)

@androidx.annotation.StringRes
fun NovelLanguageFilter.labelRes(): UiStringId = when (this) {
    NovelLanguageFilter.ALL -> Res.string.novel_ranking_filter_all
    NovelLanguageFilter.CHINESE -> Res.string.novel_ranking_filter_chinese
    NovelLanguageFilter.JAPANESE -> Res.string.novel_ranking_filter_japanese
}
