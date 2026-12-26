package com.pixiv.reader.core.ui.component.card

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.format.formatCountForNovel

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
