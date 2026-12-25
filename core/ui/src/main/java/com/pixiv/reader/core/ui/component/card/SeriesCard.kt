package com.pixiv.reader.core.ui.component.card

import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
} else SeriesCardData(
    title = title.orEmpty(),
    caption = info?.caption,
    coverUrl = mangaCover ?: info?.coverUrl,
    partsCount = published_content_count,
    totalChars = info?.totalChars ?: 0,
    isConcluded = info?.isConcluded,
    authorName = user?.name,
    authorAvatarUrl = user?.profile_image_urls?.best(),
    updatedAt = last_published_content_datetime?.take(10),
)

@OptIn(ExperimentalLayoutApi::class)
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
