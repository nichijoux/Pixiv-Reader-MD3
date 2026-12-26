package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.core.network.model.watchWork
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.api.model.WatchlistSeries
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.common.model.SeriesDetailInfo

fun WatchlistSeries.toSeriesCardData(
    info: SeriesDetailInfo?,
    maskedTitle: String,
    mangaCover: String? = null,
): SeriesCardData = if (isMasked) {
    SeriesCardData(title = maskedTitle)
} else watchWork(novel = mangaCover == null).seriesCard(info, mangaCover)

@Composable
fun SeriesCard(
    data: SeriesCardData,
    onClick: () -> Unit,
    onOpenAuthor: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    SeriesCardLayout(
        data = data,
        formatCharacters = { formatCountForNovel(it) },
        onClick = onClick,
        resources = pixivCardResources,
        onOpenAuthor = onOpenAuthor,
        modifier = modifier,
    )
}
