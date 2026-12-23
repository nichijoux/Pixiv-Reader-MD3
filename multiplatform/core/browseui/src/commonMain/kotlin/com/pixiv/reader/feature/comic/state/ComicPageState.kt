package com.pixiv.reader.feature.comic.state

import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicTile

data class ComicRankingPage(
    val labels: List<String> = emptyList(),
    val selectedMode: ComicRankingMode = ComicRankingMode.WEEKLY,
    val selectedLabel: String? = null,
    val loadState: LoadState<List<ComicTile>> = LoadState.Loading,
)

data class ComicChaptersPage(
    val ascending: Boolean = true,
    val loadState: LoadState<List<ComicChapterEntry>> = LoadState.Loading,
)
